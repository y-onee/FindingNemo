package main.master;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Persists sharding metadata so Master can restore shard routing after restart.
 * Stored alongside replication metadata but in a separate JSON file.
 */
public class ShardingPersistence {

    private static final String SHARDING_FILE = "gdc_sharding.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static class ShardRecord {
        public String key; // db.table
        public String type; // HORIZONTAL or VERTICAL
        public String shardColumn; // horizontal only
        public Map<String, String> valueToNode; // horizontal
        public Map<String, List<String>> nodeToColumns; // vertical
        public List<String> columns; // table columns (without implicit id)
    }

    public static void saveSharding(Map<String, CatalogManager.ShardMetadata> shardMap) {
        List<ShardRecord> records = new ArrayList<>();
        for (Map.Entry<String, CatalogManager.ShardMetadata> entry : shardMap.entrySet()) {
            CatalogManager.ShardMetadata meta = entry.getValue();
            if (meta == null || meta.getType() == CatalogManager.ShardMetadata.ShardType.NONE) {
                continue;
            }
            ShardRecord record = new ShardRecord();
            record.key = entry.getKey();
            record.type = meta.getType().name();
            record.shardColumn = meta.getShardColumn();
            record.valueToNode = meta.getValueToNode();
            record.nodeToColumns = meta.getNodeToColumns();
            record.columns = meta.getColumns();
            records.add(record);
        }

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(new File(SHARDING_FILE)))) {
            writer.write(GSON.toJson(records));
        } catch (Exception e) {
            System.err.println("Error saving sharding metadata: " + e.getMessage());
        }
    }

    public static Map<String, ShardRecord> loadSharding() {
        Map<String, ShardRecord> map = new HashMap<>();
        File file = new File(SHARDING_FILE);
        if (!file.exists()) {
            return map;
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            Type listType = new TypeToken<List<ShardRecord>>(){}.getType();
            List<ShardRecord> records = GSON.fromJson(reader, listType);
            if (records != null) {
                for (ShardRecord r : records) {
                    if (r != null && r.key != null) {
                        map.put(r.key, r);
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Error loading sharding metadata: " + e.getMessage());
        }
        return map;
    }
}

