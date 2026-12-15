package com.medusa.testmodules;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.Objects;

/**
 * Names the folders under {@code src/test/resources/test-modules} that belong to a test
 * configuration. They act as the module's JAR: only that test finds their descriptor and migrations.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface ModuleResources {

    String[] value();

    final class Loader {

        private Loader() {
        }

        /** A class loader that also sees the resources of these configurations. */
        public static ClassLoader with(ClassLoader parent, Class<?>... configurations) {
            URL[] folders = Arrays.stream(configurations)
                    .map(configuration -> configuration.getAnnotation(ModuleResources.class))
                    .filter(Objects::nonNull)
                    .flatMap(resources -> Arrays.stream(resources.value()))
                    .map(folder -> Objects.requireNonNull(parent.getResource("test-modules/" + folder + "/"), folder))
                    .toArray(URL[]::new);
            return new URLClassLoader(folders, parent);
        }
    }
}
