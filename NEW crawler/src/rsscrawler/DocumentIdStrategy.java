package rsscrawler;

public enum DocumentIdStrategy {

    TITLE_AND_DATE,
    LINK;

    public static DocumentIdStrategy fromEnv() {
        String value = EnvSettings.get("DOCUMENT_ID_STRATEGY", "link");
        if ("title_date".equals(value) || "title-and-date".equals(value)) {
            return TITLE_AND_DATE;
        }
        if ("link".equals(value)) {
            return LINK;
        }
        System.err.println("Неизвестный DOCUMENT_ID_STRATEGY=" + value + ", используется link");
        return LINK;
    }

    public String description() {
        return this == TITLE_AND_DATE
                ? "SHA-256(заголовок|дата публикации)"
                : "SHA-256(ссылка)";
    }
}
