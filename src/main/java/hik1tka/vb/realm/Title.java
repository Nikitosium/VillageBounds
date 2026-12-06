package hik1tka.vb.realm;

/** Титули гравця (або сутності): Knight володіє селом, Baron містом, King королівством. */
public enum Title {
    KNIGHT("Knight"),
    BARON("Baron"),
    KING("King");

    private final String id;

    Title(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public static Title fromString(String value) {
        for (Title title : values()) {
            if (title.id.equalsIgnoreCase(value)) {
                return title;
            }
        }
        return null;
    }
}
