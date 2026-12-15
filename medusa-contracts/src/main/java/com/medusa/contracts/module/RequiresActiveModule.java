package com.medusa.contracts.module;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rejects calls while the named module is not active. Every controller of a module must carry this
 * annotation, because a deactivated module's endpoints still exist. It also works on any other
 * Spring bean, for calls that come from outside the bean.
 *
 * <p>It does not check permissions. An active module still needs its own permission checks.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface RequiresActiveModule {

    /** Identifier of the module, as in its {@link ModuleDescriptor}. */
    String value();
}
