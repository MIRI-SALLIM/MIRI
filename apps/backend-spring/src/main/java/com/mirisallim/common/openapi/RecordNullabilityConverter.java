package com.mirisallim.common.openapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.Iterator;
import org.jspecify.annotations.Nullable;

/**
 * Marks record components as required, and {@code @Nullable} ones as nullable, in the contract.
 * Without this every response field looks optional to the generated frontend types.
 */
final class RecordNullabilityConverter implements ModelConverter {

  private static final String REF_PREFIX = "#/components/schemas/";

  @Override
  public @Nullable Schema<?> resolve(
      AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
    if (!chain.hasNext()) {
      return null;
    }
    Schema<?> resolved = chain.next().resolve(type, context, chain);
    if (resolved == null || type.getType() == null) {
      return resolved;
    }
    Class<?> raw = Json.mapper().constructType(type.getType()).getRawClass();
    if (raw.isRecord()) {
      Schema<?> model = definition(resolved, context);
      if (model != null && model.getProperties() != null) {
        describe(raw, model);
      }
    }
    return resolved;
  }

  private static @Nullable Schema<?> definition(Schema<?> resolved, ModelConverterContext context) {
    String ref = resolved.get$ref();
    return ref == null
        ? resolved
        : context.getDefinedModels().get(ref.substring(REF_PREFIX.length()));
  }

  private static void describe(Class<?> record, Schema<?> model) {
    boolean omitsNull = omitsNull(record);
    for (RecordComponent component : record.getRecordComponents()) {
      String name = jsonName(component);
      Schema<?> property = model.getProperties().get(name);
      if (property == null) {
        continue;
      }
      boolean nullable = component.getAnnotatedType().isAnnotationPresent(Nullable.class);
      if (!nullable || !omitsNull) {
        require(model, name);
      }
      if (nullable && !omitsNull) {
        allowNull(property);
      }
      if (property.getItems() != null
          && component.getAnnotatedType() instanceof AnnotatedParameterizedType list
          && list.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(Nullable.class)) {
        allowNull(property.getItems());
      }
    }
  }

  private static boolean omitsNull(Class<?> record) {
    JsonInclude include = record.getAnnotation(JsonInclude.class);
    return include != null && include.value() == JsonInclude.Include.NON_NULL;
  }

  private static String jsonName(RecordComponent component) {
    JsonProperty property = component.getAccessor().getAnnotation(JsonProperty.class);
    return property == null || property.value().isEmpty() ? component.getName() : property.value();
  }

  private static void require(Schema<?> model, String name) {
    if (model.getRequired() == null || !model.getRequired().contains(name)) {
      model.addRequiredItem(name);
    }
  }

  private static void allowNull(Schema<?> schema) {
    if (schema.getTypes() == null && schema.getType() != null) {
      schema.addType(schema.getType());
    }
    schema.addType("null");
  }
}
