package dev.span.utils;

import java.util.*;

public class Args {

    private final Map<String, String> map = new HashMap<>();

    public Args(String[] args) {
        for (int i = 0; i < args.length; i++) {
            if (args[i].startsWith("--")) {
                String key = args[i];
                String val = (i + 1 < args.length && !args[i + 1].startsWith("--"))
                        ? args[++i]
                        : "true";
                map.put(key, val);
            }
        }
    }

    public boolean has(String key) {
        return map.containsKey(key);
    }

    public String get(String key, String def) {
        return map.getOrDefault(key, def);
    }

    public int getInt(String key, int def) {
        return map.containsKey(key) ? Integer.parseInt(map.get(key)) : def;
    }
}
