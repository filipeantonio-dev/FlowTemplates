package wfa.flowtemplates.core;

import java.util.List;

/**
 * Strategy that physically creates a new service from a template.
 * All validation happens before the cloner is called (see {@link AdminServices}).
 *
 * Implementations:
 * <ul>
 * <li>{@code file} – {@link FileTemplateCloner}: writes node.ndf/flow.xml and reloads the
 * target package. Works on every IS version; briefly reloads the target package.</li>
 * <li>{@code internal} – {@link InternalTemplateCloner}: registers the node through
 * internal namespace APIs, no reload. Experimental until the Phase 0 spike confirms the API.</li>
 * <li>{@code auto} – internal if available, otherwise file.</li>
 * </ul>
 */
public interface TemplateCloner {

    /** Short id reported in the {@code cloneStrategy} output. */
    String id();

    /** Whether this strategy can run on the current server. */
    boolean isAvailable();

    /**
     * @param warnings mutable list for non-fatal remarks returned to the caller
     */
    void cloneTemplate(TemplateCatalog.Template template, String targetPackage, String targetService,
            String comment, List<String> warnings) throws FlowTemplatesException;

    /** One service to create in a batch. */
    final class Request {
        public final TemplateCatalog.Template template;
        public final String targetService;
        public final String comment;

        public Request(TemplateCatalog.Template template, String targetService, String comment) {
            this.template = template;
            this.targetService = targetService;
            this.comment = comment;
        }
    }

    /**
     * Creates several services in one target package with a single registration step
     * (one package reload for the file strategy). All-or-nothing.
     */
    void cloneBatch(List<Request> requests, String targetPackage, List<String> warnings) throws FlowTemplatesException;

    /** Factory honouring {@code clone.strategy}. */
    final class Factory {
        private Factory() {
        }

        public static TemplateCloner create(PackageConfig cfg) throws FlowTemplatesException {
            String s = cfg.cloneStrategy().toLowerCase();
            FileTemplateCloner file = new FileTemplateCloner(cfg.reloadService());
            InternalTemplateCloner internal = new InternalTemplateCloner(file);
            if ("file".equals(s)) {
                return file;
            }
            if ("internal".equals(s)) {
                if (!internal.isAvailable()) {
                    throw new FlowTemplatesException(ErrorCode.UNSUPPORTED_VERSION,
                            "clone.strategy=internal is not supported on this Integration Server");
                }
                return internal;
            }
            if ("auto".equals(s)) {
                return internal.isAvailable() ? internal : file;
            }
            throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "Unknown clone.strategy '" + s + "'");
        }
    }
}
