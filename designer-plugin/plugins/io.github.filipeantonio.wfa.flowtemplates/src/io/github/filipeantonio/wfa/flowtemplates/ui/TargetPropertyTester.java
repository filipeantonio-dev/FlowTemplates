package io.github.filipeantonio.wfa.flowtemplates.ui;

import org.eclipse.core.expressions.PropertyTester;

/**
 * Property {@code io.github.filipeantonio.wfa.flowtemplates.isTemplateTarget}: true when the
 * selected element is an IS package or folder (remote or LSD). Used by plugin.xml to show the
 * "Flow Templates" menu. Protected packages still show the menu, with a disabled explanation.
 */
public class TargetPropertyTester extends PropertyTester {

    public static final String PROPERTY = "isTemplateTarget";

    @Override
    public boolean test(Object receiver, String property, Object[] args, Object expectedValue) {
        if (!PROPERTY.equals(property)) {
            return false;
        }
        return SelectionContextResolver.resolveElement(receiver) != null;
    }
}
