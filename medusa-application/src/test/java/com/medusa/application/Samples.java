package com.medusa.application;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Values that pass a request's own checks, made from its Java type and its validation annotations,
 * so that a call reaches the code behind it. Used by {@link EndpointSecurityIT}.
 */
final class Samples {

    /** Tried in turn against a field's pattern; the first that fits is used. */
    private static final List<String> CANDIDATES = List.of("x1", "abc", "ab", "asc", "x", "1");

    /** Parameters that must name something that exists: a list of saved views, an entity with custom fields. */
    private static final Map<String, String> NAMED = Map.of(
            "list", "inventory.products",
            "entity", "inventory.product");

    private Samples() {
    }

    /** A value for this type, as JSON would carry it: maps for records, lists, strings and numbers. */
    static Object value(Type type, String name, AnnotatedElement annotations) {
        return value(type, name, annotations, 0);
    }

    /** Records that hold themselves, such as conditions within conditions, stop after a few levels. */
    private static Object value(Type type, String name, AnnotatedElement annotations, int depth) {
        Class<?> raw = raw(type);
        if (raw == String.class) {
            return text(name, annotations);
        }
        if (raw == UUID.class) {
            return UUID.randomUUID().toString();
        }
        if (raw == boolean.class || raw == Boolean.class) {
            return false;
        }
        if (raw == int.class || raw == Integer.class || raw == long.class || raw == Long.class
                || raw == short.class || raw == Short.class) {
            return Math.max(1, minimum(annotations));
        }
        if (raw == BigDecimal.class || raw == double.class || raw == Double.class) {
            return BigDecimal.valueOf(Math.max(1, minimum(annotations)));
        }
        if (raw == LocalDate.class) {
            return LocalDate.now().toString();
        }
        if (raw == LocalTime.class) {
            return "09:00:00";
        }
        if (raw == Instant.class || raw == OffsetDateTime.class) {
            return Instant.now().toString();
        }
        if (raw.isEnum()) {
            return raw.getEnumConstants()[0].toString();
        }
        if (Collection.class.isAssignableFrom(raw)) {
            Type element = argument(type, 0);
            Size size = annotations == null ? null : annotations.getAnnotation(Size.class);
            int count = depth > 3 ? 0 : Math.max(1, size == null ? 1 : size.min());
            return java.util.stream.IntStream.range(0, count)
                    .mapToObj(index -> value(element, name, annotated(type, 0), depth + 1))
                    .toList();
        }
        if (Map.class.isAssignableFrom(raw)) {
            Size size = annotations == null ? null : annotations.getAnnotation(Size.class);
            boolean needed = annotations != null && annotations.isAnnotationPresent(NotEmpty.class)
                    || size != null && size.min() > 0;
            return needed ? Map.of("x1", "x1") : Map.of();
        }
        if (raw.isRecord() && depth <= 6) {
            Map<String, Object> fields = new LinkedHashMap<>();
            for (RecordComponent component : raw.getRecordComponents()) {
                fields.put(component.getName(), value(component.getGenericType(), component.getName(),
                        merged(component), depth + 1));
            }
            return fields;
        }
        return Map.of();
    }

    /** A value as it goes in a path or a query; a list as values separated by commas. */
    static String text(Object value) {
        return value instanceof Collection<?> values
                ? String.join(",", values.stream().map(Object::toString).toList())
                : value.toString();
    }

    private static String text(String name, AnnotatedElement annotations) {
        String lower = name.toLowerCase();
        if (NAMED.containsKey(name)) {
            return NAMED.get(name);
        }
        if ((annotations != null && annotations.isAnnotationPresent(Email.class)) || lower.contains("email")) {
            return "someone@example.com";
        }
        if (lower.contains("url")) {
            return "https://example.com/hook";
        }
        if (lower.equals("currency")) {
            return "INR";
        }
        jakarta.validation.constraints.Pattern pattern = annotations == null
                ? null : annotations.getAnnotation(jakarta.validation.constraints.Pattern.class);
        Size size = annotations == null ? null : annotations.getAnnotation(Size.class);
        String text = "x1";
        if (pattern != null) {
            Pattern regex = Pattern.compile(pattern.regexp());
            text = CANDIDATES.stream().filter(candidate -> regex.matcher(candidate).matches()).findFirst()
                    .orElse("x1");
        }
        if (size != null && text.length() < size.min()) {
            text = text + "x".repeat(size.min() - text.length());
        }
        return text;
    }

    private static long minimum(AnnotatedElement annotations) {
        if (annotations == null) {
            return 0;
        }
        Min min = annotations.getAnnotation(Min.class);
        if (min != null) {
            return min.value();
        }
        DecimalMin decimal = annotations.getAnnotation(DecimalMin.class);
        return decimal == null ? 0 : new BigDecimal(decimal.value()).setScale(0, java.math.RoundingMode.CEILING)
                .longValue();
    }

    /** A record component's annotations sit on its field or on its accessor. */
    private static AnnotatedElement merged(RecordComponent component) {
        try {
            return component.getDeclaringRecord().getDeclaredField(component.getName());
        } catch (NoSuchFieldException exception) {
            return component;
        }
    }

    /** The annotations on a type argument, such as {@code List<@NotBlank String>}; none are needed here. */
    private static AnnotatedElement annotated(Type type, int index) {
        return null;
    }

    private static Type argument(Type type, int index) {
        if (type instanceof ParameterizedType parameterized) {
            Type argument = parameterized.getActualTypeArguments()[index];
            return argument instanceof WildcardType wildcard ? wildcard.getUpperBounds()[0] : argument;
        }
        return Object.class;
    }

    private static Class<?> raw(Type type) {
        if (type instanceof Class<?> type1) {
            return type1;
        }
        if (type instanceof ParameterizedType parameterized) {
            return (Class<?>) parameterized.getRawType();
        }
        if (type instanceof WildcardType wildcard) {
            return raw(wildcard.getUpperBounds()[0]);
        }
        return Object.class;
    }
}
