package cn.ataraxia.weavepacks.core.sqlite;

import java.io.IOException;

public class SqliteFormatException extends IOException {

	private static final long serialVersionUID = 1L;

	public SqliteFormatException(String message) {
		super(message);
	}
}
