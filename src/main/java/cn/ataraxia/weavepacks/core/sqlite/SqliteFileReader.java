package cn.ataraxia.weavepacks.core.sqlite;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class SqliteFileReader implements Closeable {

	private static final int MAX_CACHED_PAGES = 64;

	private static final char BACKTICK = 0x60;

	private final Path path;
	private final FileChannel channel;
	private final SqliteLimits limits;
	private final int pageSize;
	private final int usableSize;
	private final long pageCount;
	private final Map<Long, byte[]> cache = new LinkedHashMap<>(MAX_CACHED_PAGES, 0.75f, true);
	private long totalPayload;

	private SqliteFileReader(Path path, FileChannel channel, SqliteLimits limits, int pageSize, int usableSize,
			long pageCount) {
		this.path = path;
		this.channel = channel;
		this.limits = limits;
		this.pageSize = pageSize;
		this.usableSize = usableSize;
		this.pageCount = pageCount;
	}

	public static SqliteFileReader open(Path file) throws IOException {
		return open(file, SqliteLimits.defaults());
	}

	public static SqliteFileReader open(Path file, SqliteLimits limits) throws IOException {
		long size = Files.size(file);
		if (size > limits.maxFileBytes()) {
			throw new SqliteFormatException("文件过大：" + size + " 字节，上限 " + limits.maxFileBytes());
		}
		if (size < SqliteFormat.HEADER_SIZE) {
			throw new SqliteFormatException("文件太小，不像一个 SQLite 数据库");
		}
		FileChannel channel = FileChannel.open(file, StandardOpenOption.READ);
		try {
			byte[] header = new byte[SqliteFormat.HEADER_SIZE];
			readFully(channel, ByteBuffer.wrap(header), 0);
			for (int i = 0; i < 15; i++) {
				if (header[i] != SqliteFormat.MAGIC[i]) {
					throw new SqliteFormatException("不是 SQLite 3 数据库（文件头魔数不匹配）");
				}
			}
			int pageSize = SqliteFormat.readShort(header, 16);
			if (pageSize == 1) {
				pageSize = 65536;
			}
			if (pageSize < 512 || pageSize > 65536 || Integer.bitCount(pageSize) != 1) {
				throw new SqliteFormatException("页大小非法：" + pageSize);
			}
			int reserved = header[20] & 0xFF;
			if (reserved >= pageSize) {
				throw new SqliteFormatException("每页保留区非法：" + reserved);
			}
			int encoding = (int) SqliteFormat.readInt(header, 56);
			if (encoding != 0 && encoding != 1) {

				throw new SqliteFormatException("只支持 UTF-8 文本编码，这个文件是：" + encoding);
			}
			if (size % pageSize != 0) {
				throw new SqliteFormatException("文件长度不是页大小的整数倍，文件已损坏");
			}
			long pageCount = size / pageSize;

			return new SqliteFileReader(file, channel, limits, pageSize, pageSize - reserved, pageCount);
		} catch (IOException | RuntimeException e) {
			channel.close();
			throw e;
		}
	}

	public Path path() {
		return path;
	}

	public List<SqliteTable> tables() throws IOException {
		return tables(null);
	}

	public List<SqliteTable> tables(java.util.Set<String> wanted) throws IOException {
		List<SqliteTable> result = new ArrayList<>();
		for (Cell cell : walkTree(1, SqliteFormat.HEADER_SIZE)) {
			Object[] row = decodeRecord(cell.payload);
			if (row.length < 5) {
				continue;
			}
			String type = asString(row[0]);
			String name = asString(row[1]);
			long rootPage = asLong(row[3]);
			String sql = asString(row[4]);
			if (!"table".equals(type) || name == null) {
				continue;
			}
			if (name.toLowerCase(Locale.ROOT).startsWith("sqlite_")) {
				continue;
			}
			if (wanted != null && !containsIgnoreCase(wanted, name)) {
				continue;
			}
			List<String> columns = sql == null || sql.isBlank()
					? List.of()
					: parseColumnNames(sql);
			List<Cell> cells = walkTree(rootPage, 0);
			cells.sort(Comparator.comparingLong(Cell::rowid));
			List<Object[]> rows = new ArrayList<>(cells.size());
			for (Cell c : cells) {
				rows.add(decodeRecord(c.payload));
			}
			result.add(new SqliteTable(name, sql == null ? "" : sql, columns, rows));
		}
		return result;
	}

	private static boolean containsIgnoreCase(Set<String> names, String name) {
		for (String candidate : names) {
			if (candidate.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	public SqliteTable table(String name) throws IOException {
		for (SqliteTable table : tables()) {
			if (table.name().equalsIgnoreCase(name)) {
				return table;
			}
		}
		throw new SqliteFormatException("备份里缺少表：" + name);
	}

	private List<Cell> walkTree(long rootPage, int headerOffset) throws IOException {
		List<Cell> cells = new ArrayList<>();
		Set<Long> visited = new HashSet<>();
		Deque<Long> stack = new ArrayDeque<>();
		stack.push(rootPage);
		while (!stack.isEmpty()) {
			long pageNo = stack.pop();
			if (pageNo < 1 || pageNo > pageCount) {
				throw new SqliteFormatException("页号越界：" + pageNo + "（共 " + pageCount + " 页）");
			}
			if (!visited.add(pageNo)) {
				throw new SqliteFormatException("b-tree 出现环，页 " + pageNo + " 被访问了两次");
			}
			if (visited.size() > limits.maxPages()) {
				throw new SqliteFormatException("页数超过上限：" + limits.maxPages());
			}
			byte[] page = readPage(pageNo);
			int off = pageNo == 1 ? headerOffset : 0;
			int type = page[off] & 0xFF;
			int count = SqliteFormat.readShort(page, off + 3);
			if (count < 0 || count > (pageSize - off - 8) / 2) {
				throw new SqliteFormatException("单元数量不合理：" + count);
			}
			int pointerOffset = off + (type == SqliteFormat.PAGE_TYPE_INTERIOR_TABLE ? 12 : 8);
			if (type == SqliteFormat.PAGE_TYPE_LEAF_TABLE) {
				for (int i = 0; i < count; i++) {
					int cellOff = SqliteFormat.readShort(page, pointerOffset + 2 * i);
					cells.add(decodeLeafCell(page, cellOff));
				}
			} else if (type == SqliteFormat.PAGE_TYPE_INTERIOR_TABLE) {
				long rightMost = SqliteFormat.readInt(page, off + 8);

				for (int i = count - 1; i >= 0; i--) {
					long child = SqliteFormat.readInt(page, SqliteFormat.readShort(page, pointerOffset + 2 * i));
					stack.push(child);
				}
				stack.push(rightMost);
			} else {
				throw new SqliteFormatException("未知的页类型：" + type);
			}
		}
		return cells;
	}

	private Cell decodeLeafCell(byte[] page, int cellOff) throws IOException {
		if (cellOff < 0 || cellOff >= pageSize) {
			throw new SqliteFormatException("单元偏移越界：" + cellOff);
		}
		long[] value = new long[1];
		int used = SqliteFormat.readVarint(page, cellOff, pageSize, value);
		long payloadLen = value[0];
		if (payloadLen < 0 || payloadLen > limits.maxPayloadBytes()) {
			throw new SqliteFormatException("单条负载过大：" + payloadLen);
		}
		int off = cellOff + used;
		used = SqliteFormat.readVarint(page, off, pageSize, value);
		long rowid = value[0];
		off += used;

		int total = (int) payloadLen;
		int local = localSize(total);
		if (off + local > pageSize) {
			throw new SqliteFormatException("单元内容越过页边界");
		}
		byte[] payload = new byte[total];
		System.arraycopy(page, off, payload, 0, local);
		off += local;

		if (local < total) {
			long next = SqliteFormat.readInt(page, off);
			int copied = local;
			int hops = 0;
			while (copied < total) {
				if (next < 1 || next > pageCount) {
					throw new SqliteFormatException("溢出页页号越界：" + next);
				}
				if (++hops > limits.maxOverflowPages()) {
					throw new SqliteFormatException("溢出链过长，疑似文件被构造过");
				}
				byte[] overflow = readPage(next);
				int chunk = Math.min(usableSize - 4, total - copied);
				if (chunk <= 0) {
					throw new SqliteFormatException("溢出链长度与负载不匹配");
				}
				System.arraycopy(overflow, 4, payload, copied, chunk);
				copied += chunk;
				next = SqliteFormat.readInt(overflow, 0);
			}
		}

		totalPayload += total;
		if (totalPayload > limits.maxTotalPayloadBytes()) {
			throw new SqliteFormatException("累计负载超过上限：" + limits.maxTotalPayloadBytes());
		}
		return new Cell(rowid, payload);
	}

	private int localSize(int payloadLen) {
		int maxLocal = usableSize - 35;
		int minLocal = ((usableSize - 12) * 32 / 255) - 23;
		if (payloadLen <= maxLocal) {
			return payloadLen;
		}
		int surplus = minLocal + (payloadLen - minLocal) % (usableSize - 4);
		return surplus <= maxLocal ? surplus : minLocal;
	}

	private byte[] readPage(long pageNo) throws IOException {
		byte[] cached = cache.get(pageNo);
		if (cached != null) {
			return cached;
		}
		byte[] page = new byte[pageSize];
		readFully(channel, ByteBuffer.wrap(page), (pageNo - 1) * pageSize);
		if (cache.size() >= MAX_CACHED_PAGES) {
			cache.remove(cache.keySet().iterator().next());
		}
		cache.put(pageNo, page);
		return page;
	}

	private static void readFully(FileChannel channel, ByteBuffer buffer, long position) throws IOException {
		long pos = position;
		while (buffer.hasRemaining()) {
			int read = channel.read(buffer, pos);
			if (read < 0) {
				throw new SqliteFormatException("文件比预期的短，可能被截断了");
			}
			pos += read;
		}
	}

	@Override
	public void close() throws IOException {
		channel.close();
	}

	static Object[] decodeRecord(byte[] payload) throws SqliteFormatException {
		long[] value = new long[1];
		int used = SqliteFormat.readVarint(payload, 0, payload.length, value);
		int headerLen = (int) value[0];
		if (headerLen <= 0 || headerLen > payload.length) {
			throw new SqliteFormatException("记录头长度非法：" + headerLen);
		}
		List<Integer> types = new ArrayList<>();
		int pos = used;
		while (pos < headerLen) {
			int n = SqliteFormat.readVarint(payload, pos, headerLen, value);
			pos += n;
			if (value[0] < 0 || value[0] > Integer.MAX_VALUE) {
				throw new SqliteFormatException("serial type 非法");
			}
			types.add((int) value[0]);
		}
		Object[] values = new Object[types.size()];
		int body = headerLen;
		for (int i = 0; i < types.size(); i++) {
			int type = types.get(i);
			int len = SqliteFormat.serialLen(type);
			if (len < 0) {
				throw new SqliteFormatException("serial type 非法：" + type);
			}
			if (body + len > payload.length) {
				throw new SqliteFormatException("记录体越过负载边界");
			}
			values[i] = decodeValue(type, payload, body, len);
			body += len;
		}
		return values;
	}

	private static Object decodeValue(int type, byte[] payload, int offset, int len) throws SqliteFormatException {
		if (type == 0) {
			return null;
		}
		if (type == 8) {
			return 0L;
		}
		if (type == 9) {
			return 1L;
		}
		if (type == 7) {
			long bits = readBigEndian(payload, offset, 8);
			return Double.longBitsToDouble(bits);
		}
		if (type >= 1 && type <= 6) {
			return readBigEndian(payload, offset, len);
		}
		byte[] bytes = new byte[len];
		System.arraycopy(payload, offset, bytes, 0, len);
		if (SqliteFormat.isText(type)) {
			return new String(bytes, StandardCharsets.UTF_8);
		}
		if (SqliteFormat.isBlob(type)) {
			return bytes;
		}
		throw new SqliteFormatException("不支持的 serial type：" + type);
	}

	private static long readBigEndian(byte[] buffer, int offset, int len) {
		long value = 0;
		for (int i = 0; i < len; i++) {
			value = (value << 8) | (buffer[offset + i] & 0xFF);
		}

		int shift = 64 - len * 8;
		return (shift == 0) ? value : (value << shift) >> shift;
	}

	private static String asString(Object value) {
		return value instanceof String s ? s : null;
	}

	private static long asLong(Object value) {
		return value instanceof Number n ? n.longValue() : 0L;
	}

	static List<String> parseColumnNames(String sql) {
		int open = sql.indexOf('(');
		if (open < 0) {
			return List.of();
		}
		List<String> parts = new ArrayList<>();
		int depth = 0;
		int start = open + 1;
		boolean inQuote = false;
		char quote = 0;
		for (int i = open + 1; i < sql.length(); i++) {
			char c = sql.charAt(i);
			if (inQuote) {
				if (c == quote) {
					inQuote = false;
				}
				continue;
			}
			if (c == '\'' || c == '"' || c == '\u0060' || c == '[') {
				inQuote = true;
				quote = c == '[' ? ']' : c;
				continue;
			}
			if (c == '(') {
				depth++;
			} else if (c == ')') {
				if (depth == 0) {
					parts.add(sql.substring(start, i));
					break;
				}
				depth--;
			} else if (c == ',' && depth == 0) {
				parts.add(sql.substring(start, i));
				start = i + 1;
			}
		}
		List<String> columns = new ArrayList<>();
		for (String part : parts) {
			String trimmed = part.trim();
			if (trimmed.isEmpty()) {
				continue;
			}
			String upper = trimmed.toUpperCase(Locale.ROOT);
			if (upper.startsWith("PRIMARY ") || upper.startsWith("UNIQUE") || upper.startsWith("CHECK")
					|| upper.startsWith("FOREIGN") || upper.startsWith("CONSTRAINT")) {
				continue;
			}
			String name = firstToken(trimmed);
			if (!name.isEmpty()) {
				columns.add(name);
			}
		}
		return columns;
	}

	private static String firstToken(String text) {
		if (text.isEmpty()) {
			return "";
		}
		char first = text.charAt(0);
		char closing = switch (first) {
			case '"' -> '"';
			case '\'' -> '\'';
			case '\u0060' -> '\u0060';
			case '[' -> ']';
			default -> 0;
		};
		if (closing != 0) {
			int end = text.indexOf(closing, 1);
			return end < 0 ? text.substring(1) : text.substring(1, end);
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (Character.isWhitespace(c) || c == '(') {
				break;
			}
			sb.append(c);
		}
		return sb.toString();
	}

	private record Cell(long rowid, byte[] payload) {
	}
}
