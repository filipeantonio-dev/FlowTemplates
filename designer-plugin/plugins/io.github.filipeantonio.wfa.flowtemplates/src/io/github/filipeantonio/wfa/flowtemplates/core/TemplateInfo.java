package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A template as listed by {@code wfa.templates.admin:listTemplates}. */
public final class TemplateInfo {

    /** Category of templates directly below the root namespace. */
    public static final String GENERAL = "general";

    private final String sourcePackage;
    private final String templateService;
    private final String category;
    private final String name;
    private final String description;
    private final List<FieldInfo> inputs;
    private final List<FieldInfo> outputs;

    public TemplateInfo(String sourcePackage, String templateService, String category, String name,
            String description, List<FieldInfo> inputs, List<FieldInfo> outputs) {
        this.sourcePackage = sourcePackage;
        this.templateService = templateService;
        this.category = category;
        this.name = name;
        this.description = description;
        this.inputs = Collections.unmodifiableList(inputs);
        this.outputs = Collections.unmodifiableList(outputs);
    }

    public String getSourcePackage() { return sourcePackage; }
    public String getTemplateService() { return templateService; }
    public String getCategory() { return category; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public List<FieldInfo> getInputs() { return inputs; }
    public List<FieldInfo> getOutputs() { return outputs; }

    /** "Package ClientA_Templates". */
    public String getOriginLabel() {
        return "package " + sourcePackage;
    }

    /**
     * Folder path below the root as menu segments: "integration.rest" → [integration, rest];
     * templates directly below the root → [].
     */
    public List<String> getCategoryPath() {
        List<String> out = new ArrayList<>();
        if (category == null || category.isEmpty() || GENERAL.equals(category)) {
            return out;
        }
        for (String s : category.split("\\.")) {
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }
}
