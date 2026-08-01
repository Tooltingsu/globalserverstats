package com.codex.globalstats.common;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class UsercacheNames {
    private static final Pattern ENTRY = Pattern.compile("\\{[^{}]*}");
    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"");
    private static final Pattern UUID_FIELD = Pattern.compile("\"uuid\"\\s*:\\s*\"([0-9a-fA-F\\-]{32,36})\"");

    private UsercacheNames() {
    }

    public static Map<UUID, String> load(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }

        String json = Files.readString(file, StandardCharsets.UTF_8);
        Map<UUID, String> names = new HashMap<>();
        Matcher entryMatcher = ENTRY.matcher(json);
        while (entryMatcher.find()) {
            String object = entryMatcher.group();
            Matcher nameMatcher = NAME.matcher(object);
            Matcher uuidMatcher = UUID_FIELD.matcher(object);
            if (!nameMatcher.find() || !uuidMatcher.find()) {
                continue;
            }
            String name = unescape(nameMatcher.group(1));
            UUID uuid = parseUuid(uuidMatcher.group(1));
            if (uuid != null && name != null && !name.isBlank()) {
                names.put(uuid, name);
            }
        }
        return names;
    }

    private static UUID parseUuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String unescape(String value) {
        return value.replace("\\\"", "\"").replace("\\\\", "\\");
    }
}
