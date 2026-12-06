package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.Collections;
import java.util.List;

/** A template as listed by {@code wfa.templates.admin:listTemplates}. */
public final class TemplateInfo {

    public static final String SOURCE_BASE = "base";
    public static final String SOURCE_CUSTOM = "custom";

    private final String source;
    private final String sourcePackage;
    private final String templateService;
    private final String category;
    private final String name;
    private final String description;
    private final List<FieldInfo> inputs;
    private final List<FieldInfo> outputs;

    public TemplateInfo(String source, String sourcePackage, String templateService, String category, String name,
            String description, List<FieldInfo> inputs, List<FieldInfo> outputs) {
        this.source = source;
        this.sourcePackage = sourcePackage;
        this.templateService = templateService;
        this.category = category;
        this.name = name;
        this.description = description;
        this.inputs = Collections.unmodifiableList(inputs);
        this.outputs = Collections.unmodifiableList(outputs);
    }

    public String getSource() { return source; }
    public String getSourcePackage() { return sourcePackage; }
    public String getTemplateService() { return templateService; }
    public String getCategory() { return category; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public List<FieldInfo> getInputs() { return inputs; }
    public List<FieldInfo> getOutputs() { return outputs; }

    public boolean isBase() {
        return SOURCE_BASE.equals(source);
    }

    /** "Base" or "Custom - &lt;package&gt;". */
    public String getOriginLabel() {
        return isBase() ? "Base" : "Custom - " + sourcePackage;
    }

    /** Category label for menus: core → Core, api → API, everything else capitalised. */
    public String getCategoryLabel() {
        return categoryLabel(category);
    }

    public static String categoryLabel(String category) {
        if (category == null || category.isEmpty()) {
            return "General";
        }
        if ("api".equalsIgnoreCase(category)) {
            return "API";
        }
        return Character.toUpperCase(category.charAt(0)) + category.substring(1);
    }
}
