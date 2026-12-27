package db.migration;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.util.zip.GZIPInputStream;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

public class V50__seed_korean_regions extends BaseJavaMigration {
	private static final String SNAPSHOT = "/regions/20261001.tsv.gz";

	@Override
	public Integer getChecksum() {
		return 0x1e9bbb75;
	}

	@Override
	public void migrate(Context context) throws Exception {
		var db = context.getConnection();
		try (var reader = new BufferedReader(new InputStreamReader(
				new GZIPInputStream(getClass().getResourceAsStream(SNAPSHOT)), StandardCharsets.UTF_8));
			 var region = db.prepareStatement("""
					INSERT INTO regions(code, name, parent_code, level, is_active) VALUES (?, ?, ?, ?, true)
					ON CONFLICT (code) DO UPDATE SET name=excluded.name, parent_code=excluded.parent_code
					WHERE regions.level=excluded.level
					""");
			 var boundary = db.prepareStatement("""
					INSERT INTO region_boundaries(code,version,longitude,latitude,bounds,geometry)
					VALUES (?, DATE '2026-10-01', ?, ?, box(point(?,?),point(?,?)), CAST(? AS json))
					""");
			 var edge = db.prepareStatement("INSERT INTO region_adjacencies VALUES (?,?) ON CONFLICT DO NOTHING")) {
			int regions = 0;
			int edges = 0;
			for (String line; (line = reader.readLine()) != null;) {
				String[] fields = line.split("\\t", -1);
				if (fields.length == 11) {
					region.setString(1, fields[0]);
					region.setString(2, fields[1]);
					region.setString(3, fields[2].isEmpty() ? null : fields[2]);
					region.setString(4, fields[3]);
					if (region.executeUpdate() != 1) {
						throw new IllegalStateException("Region level collision: " + fields[0]);
					}
					boundary.setString(1, fields[0]);
					for (int index = 4; index <= 9; index++) {
						boundary.setDouble(index - 2, Double.parseDouble(fields[index]));
					}
					boundary.setString(8, fields[10]);
					addBatch(boundary, ++regions);
				} else if (fields.length == 2) {
					edge.setString(1, fields[0]);
					edge.setString(2, fields[1]);
					addBatch(edge, ++edges);
				} else {
					throw new IllegalStateException("Invalid region snapshot row");
				}
			}
			if (regions != 3831 || edges != 9795) {
				throw new IllegalStateException("Incomplete region snapshot");
			}
			boundary.executeBatch();
			edge.executeBatch();
		}
	}

	private static void addBatch(PreparedStatement statement, int count) throws java.sql.SQLException {
		statement.addBatch();
		if (count % 100 == 0) {
			statement.executeBatch();
		}
	}
}
