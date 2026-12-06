package wfa.flowtemplates.core;

import java.util.List;

/**
 * Clone strategy "internal": write the files, then register the single new node through
 * the IS internal namespace API instead of reloading the whole target package.
 *
 * STATUS: placeholder until the Phase 0 spike (docs/spike-results.md, item 1) identifies the
 * internal classes/methods that are stable across the supported IS versions. Until then
 * {@link #isAvailable()} returns false and {@code clone.strategy=auto} falls back to "file".
 *
 * Rules for the implementation (see briefing, section 4.8, strategy A):
 * <ul>
 * <li>Internal classes are accessed ONLY by reflection, inside this class.</li>
 * <li>If any expected class/method is missing, {@link #isAvailable()} must return false.</li>
 * <li>On failure after files are written, roll back exactly like {@link FileTemplateCloner}.</li>
 * </ul>
 */
public class InternalTemplateCloner implements TemplateCloner {

    private final FileTemplateCloner files;

    public InternalTemplateCloner(FileTemplateCloner files) {
        this.files = files;
    }

    public String id() {
        return "internal";
    }

    public boolean isAvailable() {
        // Pending spike: return true only when the reflective API lookup below succeeds.
        return false;
    }

    public void cloneTemplate(TemplateCatalog.Template template, String targetPackage, String targetService,
            String comment, List<String> warnings) throws FlowTemplatesException {
        if (!isAvailable()) {
            throw new FlowTemplatesException(ErrorCode.UNSUPPORTED_VERSION,
                    "Internal clone strategy is not available on this Integration Server");
        }
        List<java.io.File> created = files.writeFiles(template, targetPackage, targetService, comment);
        try {
            registerNode(targetPackage, targetService);
        } catch (Exception e) {
            FileTemplateCloner.rollback(created);
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED, "Could not register " + targetService + ": " + e, e);
        }
    }

    public void cloneBatch(List<TemplateCloner.Request> requests, String targetPackage, List<String> warnings)
            throws FlowTemplatesException {
        for (TemplateCloner.Request r : requests) {
            cloneTemplate(r.template, targetPackage, r.targetService, r.comment, warnings);
        }
    }

    /** To be implemented from the spike results (reflection only). */
    private void registerNode(String targetPackage, String targetService) throws Exception {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
