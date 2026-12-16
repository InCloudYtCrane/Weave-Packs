package cn.ataraxia.weavepacks.core.sqlite;

import java.nio.charset.StandardCharsets;

final class SqliteFormat {

	static final byte[] MAGIC = "SQLite format 3".getBytes(StandardCharsets.US_ASCII);

	static final int HEADER_SIZE = 100;

	static final int PAGE_TYPE_INTERIOR_TABLE = 0x05;
	static final int PAGE_TYPE_LEAF_TABLE = 0x0D;

	private static final int[] INT_WIDTH = { 0, 1, 2, 3, 4, 6, 8 };

	private SqliteFormat() {
	}

	static int varintLen(long value) {
		if (value < 0) {
			return 9;
		}
		int n = 1;
		while (value >= 0x80L) {
			value >>>= 7;
			n++;
		}
		return n;
	}

	static int putVarint(byte[] buffer, int offset, long value) {
		if (value >= 0 && (value & ~0x7FL) == 0) {
			buffer[offset] = (byte) value;
			return 1;
		}

		byte[] groups = new byte[9];
		int n = 0;
		long v = value;
		do {
			groups[n++] = (byte) (v & 0x7FL);
			v >>>= 7;
		} while (v != 0);
		for (int i = 0; i < n; i++) {
			int b = groups[n - 1 - i];
			if (i < n - 1) {
				b |= 0x80;
			}
			buffer[offset + i] = (byte) b;
		}
		return n;
	}

	static int readVarint(byte[] buffer, int offset, int limit, long[] out) throws SqliteFormatException {
		long value = 0;
		for (int i = 0; i < 9; i++) {
			if (offset + i >= limit) {
				throw new SqliteFormatException("varint 越过页边界");
			}
			int b = buffer[offset + i] & 0xFF;

			value = (i == 8) ? (value << 8) | b : (value << 7) | (b & 0x7F);
			if ((b & 0x80) == 0) {
				out[0] = value;
				return i + 1;
			}
		}
		throw new SqliteFormatException("varint 超过 9 字节");
	}

	static int serialTypeForLong(long value) {
		if (value == 0) {
			return 8;
		}
		if (value == 1) {
			return 9;
		}
		if (value >= -128 && value <= 127) {
			return 1;
		}
		if (value >= -32768 && value <= 32767) {
			return 2;
		}
		if (value >= -8388608 && value <= 8388607) {
			return 3;
		}
		if (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
			return 4;
		}
		if (value >= -140737488355328L && value <= 140737488355327L) {
			return 5;
		}
		return 6;
	}

	static int serialTypeForText(int byteLength) {
		return 13 + byteLength * 2;
	}

	static int serialTypeForBlob(int byteLength) {
		return 12 + byteLength * 2;
	}

	static int serialLen(int serialType) {
		if (serialType < 0) {
			return -1;
		}
		return switch (serialType) {
			case 0, 8, 9 -> 0;
			case 1, 2, 3, 4, 5, 6 -> INT_WIDTH[serialType];
			case 7 -> 8;
			default -> (serialType - 12) / 2;
		};
	}

	static boolean isText(int serialType) {
		return serialType >= 13 && serialType % 2 == 1;
	}

	static boolean isBlob(int serialType) {
		return serialType >= 12 && serialType % 2 == 0;
	}

	static void putShort(byte[] buffer, int offset, int value) {
		buffer[offset] = (byte) (value >>> 8);
		buffer[offset + 1] = (byte) value;
	}

	static int readShort(byte[] buffer, int offset) {
		return ((buffer[offset] & 0xFF) << 8) | (buffer[offset + 1] & 0xFF);
	}

	static void putInt(byte[] buffer, int offset, long value) {
		buffer[offset] = (byte) (value >>> 24);
		buffer[offset + 1] = (byte) (value >>> 16);
		buffer[offset + 2] = (byte) (value >>> 8);
		buffer[offset + 3] = (byte) value;
	}

	static long readInt(byte[] buffer, int offset) {
		return ((long) (buffer[offset] & 0xFF) << 24)
				| ((buffer[offset + 1] & 0xFF) << 16)
				| ((buffer[offset + 2] & 0xFF) << 8)
				| (buffer[offset + 3] & 0xFF);
	}
}
