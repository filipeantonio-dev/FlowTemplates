package io.github.filipeantonio.wfa.flowtemplates.core;

/** One top-level field of a template signature, as returned by listTemplates. */
public final class FieldInfo {

    private final String name;
    private final String type;
    private final int dimension;

    public FieldInfo(String name, String type, int dimension) {
        this.name = name;
        this.type = type;
        this.dimension = dimension;
    }

    public String getName() {
        return name;
    }

    /** Designer-style label, e.g. "String", "Document List". */
    public String getType() {
        return type;
    }

    public int getDimension() {
        return dimension;
    }

    @Override
    public String toString() {
        return name + " (" + type + ")";
    }
}
