package com.medusa.core.modules;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.core.modules.service.ModuleAccessGuard;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.AopUtils;
import org.springframework.aop.support.ComposablePointcut;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Role;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.authorization.method.AuthorizationInterceptorsOrder;

/**
 * Enforces {@link RequiresActiveModule} on every Spring bean, in the same way Spring Security
 * enforces {@code @PreAuthorize}. An annotation on a method replaces the one on its class.
 */
@Configuration(proxyBeanMethods = false)
class ModuleAccessConfiguration {

    /**
     * The guard is looked up on first use. This bean is created very early, and asking for the
     * guard directly would create the repositories before they can be set up completely.
     */
    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static Advisor activeModuleAdvisor(ObjectProvider<ModuleAccessGuard> guard) {
        MethodInterceptor interceptor = invocation -> {
            Class<?> type = AopUtils.getTargetClass(invocation.getThis());
            RequiresActiveModule required = AnnotatedElementUtils.findMergedAnnotation(
                    AopUtils.getMostSpecificMethod(invocation.getMethod(), type), RequiresActiveModule.class);
            if (required == null) {
                required = AnnotatedElementUtils.findMergedAnnotation(type, RequiresActiveModule.class);
            }
            guard.getObject().requireActive(required.value());
            return invocation.proceed();
        };
        ComposablePointcut annotated = new ComposablePointcut(
                new AnnotationMatchingPointcut(RequiresActiveModule.class, true))
                .union(new AnnotationMatchingPointcut(null, RequiresActiveModule.class, true));
        DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(annotated, interceptor);
        // On the same method, permissions are checked first and transactions start later.
        advisor.setOrder(AuthorizationInterceptorsOrder.PRE_AUTHORIZE.getOrder() + 1);
        return advisor;
    }
}
