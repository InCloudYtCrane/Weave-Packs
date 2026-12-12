package cn.ataraxia.weavepacks.core.sqlite;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public record SqliteTable(String name, String sql, List<String> columns, List<Object[]> rows) {

	public SqliteTable {
		columns = List.copyOf(columns);
		rows = List.copyOf(rows);
	}

	public int rowCount() {
		return rows.size();
	}

	public int columnIndex(String column) {
		for (int i = 0; i < columns.size(); i++) {
			if (columns.get(i).equalsIgnoreCase(column)) {
				return i;
			}
		}
		throw new IllegalArgumentException("表 " + name + " 没有列：" + column);
	}

	public Map<String, Integer> columnIndexes() {
		Map<String, Integer> map = new HashMap<>();
		for (int i = 0; i < columns.size(); i++) {
			map.put(columns.get(i).toLowerCase(java.util.Locale.ROOT), i);
		}
		return map;
	}
}
