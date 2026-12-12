package cn.ataraxia.weavepacks.core.sqlite;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

public final class SqliteFileWriter implements Closeable {

	public static final int DEFAULT_PAGE_SIZE = 4096;

	private static final int SQLITE_VERSION_NUMBER = 3_045_000;

	private final Path target;
	private final Path temp;
	private final FileChannel channel;
	private final int pageSize;
	private final int usableSize;
	private final int maxLocal;
	private final int minLocal;

	private final List<Table> tables = new ArrayList<>();
	private long nextPage = 2;
	private long pageCount;
	private boolean finished;
	private boolean closed;
	private boolean moved;

	public SqliteFileWriter(Path target) throws IOException {
		this(target, DEFAULT_PAGE_SIZE);
	}

	public SqliteFileWriter(Path target, int pageSize) throws IOException {
		if (pageSize < 512 || pageSize > 65536 || Integer.bitCount(pageSize) != 1) {
			throw new IllegalArgumentException("页大小必须是 512–65536 之间的 2 的幂：" + pageSize);
		}
		this.target = target;
		Path parent = target.toAbsolutePath().getParent();
		Files.createDirectories(parent);

		this.temp = Files.createTempFile(parent, target.getFileName().toString() + ".", ".part");
		this.channel = FileChannel.open(temp, StandardOpenOption.READ, StandardOpenOption.WRITE,
				StandardOpenOption.TRUNCATE_EXISTING);
		this.pageSize = pageSize;
		this.usableSize = pageSize;
		this.maxLocal = usableSize - 35;
		this.minLocal = ((usableSize - 12) * 32 / 255) - 23;
	}

	public Path target() {
		return target;
	}

	public Table createTable(String name, String sql, String... columns) {
		requireWritable();
		if (name == null || name.isBlank() || sql == null || sql.isBlank()) {
			throw new IllegalArgumentException("表名与建表语句都不能为空");
		}
		if (columns.length == 0) {
			throw new IllegalArgumentException("表至少要有一列：" + name);
		}
		Table table = new Table(name, sql, List.of(columns));
		tables.add(table);
		return table;
	}

	public final class Table {

		private final String name;
		private final String sql;
		private final List<String> columns;
		private final List<byte[]> pendingCells = new ArrayList<>();
		private final List<Leaf> leaves = new ArrayList<>();
		private int pendingBytes;
		private long rowid;
		private long lastRowid;
		private long rootPage;
		private boolean sealed;

		private Table(String name, String sql, List<String> columns) {
			this.name = name;
			this.sql = sql;
			this.columns = columns;
		}

		public String name() {
			return name;
		}

		public int columnCount() {
			return columns.size();
		}

		public Table addRow(Object... values) throws IOException {
			if (sealed) {
				throw new IllegalStateException("表已经封口：" + name);
			}
			requireWritable();
			if (values.length != columns.size()) {
				throw new IllegalArgumentException(
						name + " 有 " + columns.size() + " 列，但给了 " + values.length + " 个值");
			}
			long nextRowid = rowid + 1;
			byte[] cell = buildCell(nextRowid, values);

			if (!pendingCells.isEmpty() && pendingBytes + cell.length + 2 * (pendingCells.size() + 1) > usableSize - 8) {
				flushLeaf();
			}
			rowid = nextRowid;
			lastRowid = nextRowid;
			pendingCells.add(cell);
			pendingBytes += cell.length + 2;
			return this;
		}

		private void seal() throws IOException {
			if (sealed) {
				return;
			}
			sealed = true;
			flushLeaf();
			if (leaves.isEmpty()) {

				long pageNo = nextPage++;
				byte[] page = new byte[pageSize];
				writeTablePage(page, 0, SqliteFormat.PAGE_TYPE_LEAF_TABLE, List.of(), 0);
				writePage(pageNo, page);
				leaves.add(new Leaf(pageNo, 0));
			}
			rootPage = buildInterior(leaves);
		}

		private long buildInterior(List<Leaf> bottom) throws IOException {
			List<Leaf> level = new ArrayList<>(bottom);
			int budget = pageSize - 12;
			while (level.size() > 1) {
				List<Leaf> upper = new ArrayList<>();
				int i = 0;
				while (i < level.size()) {
					int best = 1;
					int cost = 0;

					for (int k = 2; i + k - 1 < level.size(); k++) {
						cost += 2 + 4 + SqliteFormat.varintLen(level.get(i + k - 2).maxRowid);
						if (cost > budget) {
							break;
						}
						best = k;
					}
					if (best < 2) {
						best = Math.min(2, level.size() - i);
					}
					upper.add(writeInterior(level.subList(i, i + best)));
					i += best;
				}
				level = upper;
			}
			return level.get(0).pageNo;
		}

		private Leaf writeInterior(List<Leaf> children) throws IOException {
			long pageNo = nextPage++;
			byte[] page = new byte[pageSize];
			List<byte[]> cells = new ArrayList<>(children.size() - 1);
			for (int i = 0; i < children.size() - 1; i++) {
				Leaf child = children.get(i);
				byte[] cell = new byte[4 + SqliteFormat.varintLen(child.maxRowid)];
				SqliteFormat.putInt(cell, 0, child.pageNo);
				SqliteFormat.putVarint(cell, 4, child.maxRowid);
				cells.add(cell);
			}
			Leaf last = children.get(children.size() - 1);
			writeTablePage(page, 0, SqliteFormat.PAGE_TYPE_INTERIOR_TABLE, cells, last.pageNo);
			writePage(pageNo, page);
			return new Leaf(pageNo, last.maxRowid);
		}

		private void flushLeaf() throws IOException {
			if (pendingCells.isEmpty()) {
				return;
			}
			long pageNo = nextPage++;
			byte[] page = new byte[pageSize];
			writeTablePage(page, 0, SqliteFormat.PAGE_TYPE_LEAF_TABLE, pendingCells, 0);
			writePage(pageNo, page);
			leaves.add(new Leaf(pageNo, lastRowid));
			pendingCells.clear();
			pendingBytes = 0;
		}

		private byte[] buildCell(long cellRowid, Object[] values) throws IOException {
			byte[] payload = encodeRecord(values);
			int payloadLen = payload.length;
			int local = localSize(payloadLen);
			byte[] cell = new byte[SqliteFormat.varintLen(payloadLen) + SqliteFormat.varintLen(cellRowid) + local
					+ (local < payloadLen ? 4 : 0)];
			int off = SqliteFormat.putVarint(cell, 0, payloadLen);
			off += SqliteFormat.putVarint(cell, off, cellRowid);
			System.arraycopy(payload, 0, cell, off, local);
			off += local;
			if (local < payloadLen) {

				SqliteFormat.putInt(cell, off, writeOverflow(payload, local));
			}
			return cell;
		}

		private long writeOverflow(byte[] payload, int from) throws IOException {
			int perPage = usableSize - 4;
			int remaining = payload.length - from;
			int pages = (remaining + perPage - 1) / perPage;
			long first = nextPage;
			long[] numbers = new long[pages];
			for (int i = 0; i < pages; i++) {
				numbers[i] = nextPage++;
			}
			for (int i = 0; i < pages; i++) {
				byte[] page = new byte[pageSize];
				SqliteFormat.putInt(page, 0, i + 1 < pages ? numbers[i + 1] : 0);
				int start = from + i * perPage;
				int len = Math.min(perPage, payload.length - start);
				System.arraycopy(payload, start, page, 4, len);
				writePage(numbers[i], page);
			}
			return first;
		}
	}

	private int localSize(int payloadLen) {
		if (payloadLen <= maxLocal) {
			return payloadLen;
		}
		int surplus = minLocal + (payloadLen - minLocal) % (usableSize - 4);
		return surplus <= maxLocal ? surplus : minLocal;
	}

	private void writeTablePage(byte[] page, int headerOffset, int type, List<byte[]> cells, long rightMost) {
		page[headerOffset] = (byte) type;
		int contentStart = pageSize;
		int pointerOffset = headerOffset + (type == SqliteFormat.PAGE_TYPE_INTERIOR_TABLE ? 12 : 8);
		for (int i = 0; i < cells.size(); i++) {
			byte[] cell = cells.get(i);
			contentStart -= cell.length;
			System.arraycopy(cell, 0, page, contentStart, cell.length);
			SqliteFormat.putShort(page, pointerOffset + 2 * i, contentStart);
		}
		SqliteFormat.putShort(page, headerOffset + 1, 0);
		SqliteFormat.putShort(page, headerOffset + 3, cells.size());

		SqliteFormat.putShort(page, headerOffset + 5, cells.isEmpty() ? 0 : contentStart);
		page[headerOffset + 7] = 0;
		if (type == SqliteFormat.PAGE_TYPE_INTERIOR_TABLE) {
			SqliteFormat.putInt(page, headerOffset + 8, rightMost);
		}
	}

	private static final byte[] NO_BYTES = new byte[0];

	private byte[] encodeRecord(Object[] values) {
		int count = values.length;
		int[] types = new int[count];
		byte[][] bodies = new byte[count][];
		int bodyLen = 0;
		int typeBytes = 0;
		for (int i = 0; i < count; i++) {
			Object value = values[i];
			byte[] body;
			if (value == null) {
				types[i] = 0;
				body = NO_BYTES;
			} else if (value instanceof Byte || value instanceof Short || value instanceof Integer
					|| value instanceof Long) {
				long v = ((Number) value).longValue();
				types[i] = SqliteFormat.serialTypeForLong(v);
				body = new byte[SqliteFormat.serialLen(types[i])];
				writeBigEndian(body, v);
			} else if (value instanceof Double d) {
				types[i] = 7;
				body = new byte[8];
				writeBigEndian(body, Double.doubleToLongBits(d));
			} else if (value instanceof String s) {
				body = s.getBytes(StandardCharsets.UTF_8);
				types[i] = SqliteFormat.serialTypeForText(body.length);
			} else if (value instanceof byte[] b) {
				body = b;
				types[i] = SqliteFormat.serialTypeForBlob(b.length);
			} else {
				throw new IllegalArgumentException("不支持的行值类型：" + value.getClass().getName());
			}
			bodies[i] = body;
			bodyLen += body.length;
		}
		for (int type : types) {
			typeBytes += SqliteFormat.varintLen(type);
		}

		int headerLen = typeBytes + 1;
		while (SqliteFormat.varintLen(headerLen) + typeBytes != headerLen) {
			headerLen++;
		}
		byte[] payload = new byte[headerLen + bodyLen];
		int off = SqliteFormat.putVarint(payload, 0, headerLen);
		for (int type : types) {
			off += SqliteFormat.putVarint(payload, off, type);
		}
		for (byte[] body : bodies) {
			System.arraycopy(body, 0, payload, off, body.length);
			off += body.length;
		}
		return payload;
	}

	private static void writeBigEndian(byte[] buffer, long value) {
		int len = buffer.length;
		for (int i = 0; i < len; i++) {
			buffer[len - 1 - i] = (byte) (value >>> (8 * i));
		}
	}

	private byte[] buildMasterCell(long rowid, Object[] values) {
		byte[] payload = encodeRecord(values);
		byte[] cell = new byte[SqliteFormat.varintLen(payload.length) + SqliteFormat.varintLen(rowid) + payload.length];
		int off = SqliteFormat.putVarint(cell, 0, payload.length);
		off += SqliteFormat.putVarint(cell, off, rowid);
		System.arraycopy(payload, 0, cell, off, payload.length);
		return cell;
	}

	public void finish() throws IOException {
		requireWritable();
		if (finished) {
			return;
		}
		finished = true;

		for (Table table : tables) {
			table.seal();
		}

		byte[] master = new byte[pageSize];
		List<byte[]> cells = new ArrayList<>(tables.size());
		long rowid = 0;
		for (Table table : tables) {
			Object[] values = { "table", table.name, table.name, table.rootPage, table.sql };
			cells.add(buildMasterCell(++rowid, values));
		}
		writeTablePage(master, SqliteFormat.HEADER_SIZE, SqliteFormat.PAGE_TYPE_LEAF_TABLE, cells, 0);
		writePage(1, master);

		pageCount = nextPage - 1;
		byte[] header = new byte[SqliteFormat.HEADER_SIZE];
		writeFileHeader(header);
		channel.write(ByteBuffer.wrap(header), 0);
		channel.truncate(pageCount * pageSize);
		channel.force(true);
		channel.close();
		closed = true;

		Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		moved = true;
	}

	private void writeFileHeader(byte[] header) {
		System.arraycopy(SqliteFormat.MAGIC, 0, header, 0, 15);
		header[15] = 0;
		SqliteFormat.putShort(header, 16, pageSize == 65536 ? 1 : pageSize);
		header[18] = 1;
		header[19] = 1;
		header[20] = 0;
		header[21] = 64;
		header[22] = 32;
		header[23] = 32;
		SqliteFormat.putInt(header, 24, 1);
		SqliteFormat.putInt(header, 28, (int) pageCount);
		SqliteFormat.putInt(header, 32, 0);
		SqliteFormat.putInt(header, 36, 0);
		SqliteFormat.putInt(header, 40, 1);
		SqliteFormat.putInt(header, 44, 4);
		SqliteFormat.putInt(header, 48, 0);
		SqliteFormat.putInt(header, 52, 0);
		SqliteFormat.putInt(header, 56, 1);
		SqliteFormat.putInt(header, 60, 0);
		SqliteFormat.putInt(header, 64, 0);
		SqliteFormat.putInt(header, 68, 0);
		SqliteFormat.putInt(header, 92, 1);
		SqliteFormat.putInt(header, 96, SQLITE_VERSION_NUMBER);
	}

	private void writePage(long pageNo, byte[] page) throws IOException {
		ByteBuffer buffer = ByteBuffer.wrap(page);
		long position = (pageNo - 1) * pageSize;
		while (buffer.hasRemaining()) {
			position += channel.write(buffer, position);
		}
	}

	private void requireWritable() {
		if (closed) {
			throw new IllegalStateException("写入器已经关闭");
		}
	}

	@Override
	public void close() throws IOException {
		if (closed) {
			return;
		}
		try {
			finish();
		} catch (IOException | RuntimeException e) {
			closed = true;
			try {
				channel.close();
			} catch (IOException ignored) {

			}
			Files.deleteIfExists(temp);
			throw e;
		}
	}

	public void abort() throws IOException {
		if (closed) {
			return;
		}
		closed = true;
		try {
			channel.close();
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	private record Leaf(long pageNo, long maxRowid) {
	}
}
