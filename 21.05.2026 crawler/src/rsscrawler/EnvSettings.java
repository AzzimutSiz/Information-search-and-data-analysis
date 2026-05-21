package rsscrawler;

final class EnvSettings {

    private EnvSettings() {
    }

    static String get(String key, String defaultValue) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return value.trim();
    }
}
