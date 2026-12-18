package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

/**
 * Lays the defaults written for properties outside the shared model tree (a container, a model, a
 * union, a discriminator value) over the decided fields of their models.
 */
public final class SpelledDefaults {

    private SpelledDefaults() {}

    /**
     * The shared model tree carries scalar and enum defaults only. A default this codegen spelled for a
     * property outside the tree (a container, a model, a union or a discriminator default) is laid over
     * the decided field, so its presence flags (absentable, guarded, obsolete) agree with the property
     * the template prints.
     *
     * @param models every model, by schema name
     */
    public static void overlay(final Map<String, ModelsMap> models, final ModelDescriptor descriptor,
            final UnaryOperator<String> layout) {
        for (final ModelsMap modelsMap : models.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                final Object view = model.vendorExtensions.get("decided");
                if (!(view instanceof DecidedModel)) {
                    continue;
                }
                final Map<String, String> spelled = new HashMap<>();
                final Set<String> discriminators = new HashSet<>();
                final Set<String> containers = new HashSet<>();
                final Set<String> implicit = new HashSet<>();
                for (final List<CodegenProperty> props : Arrays.asList(model.vars, model.allVars)) {
                    if (props == null) {
                        continue;
                    }
                    for (final CodegenProperty prop : props) {
                        if (prop.isDiscriminator) {
                            discriminators.add(prop.baseName);
                        }
                        if (prop.defaultValue != null && !prop.defaultValue.isEmpty()
                                && !isImplicitContainerDefault(descriptor, prop)) {
                            spelled.putIfAbsent(prop.baseName, enumMemberDefault(descriptor, layout, prop));
                            if (prop.isContainer) {
                                containers.add(prop.baseName);
                                if (!Boolean.TRUE.equals(prop.vendorExtensions.get("containerDefault"))) {
                                    implicit.add(prop.baseName);
                                }
                            }
                        }
                    }
                }
                final List<DecidedModel.Field> replaced = new ArrayList<>();
                final Map<String, DecidedModel.Field> byWire = new HashMap<>();
                for (final DecidedModel.Field field : ((DecidedModel) view).fields()) {
                    DecidedModel.Field next = field;
                    if (field.defaultText() == null && spelled.containsKey(field.wireName())
                            && !isObjectModelField(field)
                            && !isImplicitContainerOnNonContainer(
                                    containers.contains(field.wireName()), implicit.contains(field.wireName()), field)) {
                        next = field.withSpelledDefault(spelled.get(field.wireName()),
                                containers.contains(field.wireName()), descriptor);
                    }
                    final String bare = unwrappedAliasDefault(next);
                    if (bare != null) {
                        next = next.withDefault(bare);
                    }
                    next.emptyDefault(isEmptyCollectionDefault(descriptor, layout, next.defaultText()));
                    if (discriminators.contains(next.wireName())) {
                        next = next.asDiscriminator();
                    }
                    replaced.add(next);
                    byWire.putIfAbsent(next.wireName(), next);
                }
                model.vendorExtensions.put("decided", ((DecidedModel) view).withFields(replaced));
                for (final List<CodegenProperty> props :
                        Arrays.asList(model.vars, model.allVars, model.requiredVars, model.optionalVars)) {
                    if (props == null) {
                        continue;
                    }
                    for (final CodegenProperty prop : props) {
                        final DecidedModel.Field field = byWire.get(prop.baseName);
                        if (field != null) {
                            prop.vendorExtensions.put("decided", field);
                        }
                    }
                }
            }
        }
    }

    /**
     * The default of a property that references an enum and takes the default of that enum: the enum's
     * member in the descriptor's form. The base class reads the raw value through a reference into an
     * allOf (an integer for a member of an integer enum), which is no value of the enum's type.
     */
    static String enumMemberDefault(
            final ModelDescriptor descriptor, final UnaryOperator<String> layout, final CodegenProperty prop) {
        final String pattern = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER);
        if (pattern == null || prop.isContainer || !Boolean.TRUE.equals(prop.vendorExtensions.get("siblingDefaultIsEnum"))
                || prop.vendorExtensions.get("siblingDefaultEnumType") == null
                || prop.vendorExtensions.get("siblingDefaultEnumVar") == null) {
            return prop.defaultValue;
        }
        return ModelDescriptor.fill(layout.apply(pattern),
                String.valueOf(prop.vendorExtensions.get("siblingDefaultEnumType")),
                String.valueOf(prop.vendorExtensions.get("siblingDefaultEnumVar")));
    }

    /**
     * Whether the container default the base class spelled for a property is not one the schema declared
     * and the generated field is no container. A child that restates an array its parent declares as a
     * union (or a model) has the property's container shape in the base class and the parent's type here,
     * and an empty list is no value of that type.
     */
    static boolean isImplicitContainerOnNonContainer(
            final boolean container, final boolean implicit, final DecidedModel.Field field) {
        final Shape shape = field.shape();
        return container && implicit && shape != null && !shape.list() && !shape.map() && !shape.tuple();
    }

    /**
     * Whether the field holds a model: a model-typed property that also lists additional properties has
     * the base class's map literal as its default, which is no value of the model's type. A model's
     * declared default is decided before this overlay, so none is left to spell here.
     */
    static boolean isObjectModelField(final DecidedModel.Field field) {
        final Shape shape = field.shape();
        return shape != null && shape.object() && !shape.freeForm() && shape.refName() != null;
    }

    /** Whether a spelled default is the descriptor's literal for an empty list or map. */
    static boolean isEmptyCollectionDefault(
            final ModelDescriptor descriptor, final UnaryOperator<String> layout, @Nullable final String text) {
        if (text == null) {
            return false;
        }
        for (final ModelDescriptor.DefaultForm form : Arrays.asList(
                ModelDescriptor.DefaultForm.LIST, ModelDescriptor.DefaultForm.EMPTY_MAP)) {
            final String pattern = descriptor.defaultForm(form);
            if (pattern != null && text.equals(ModelDescriptor.fill(layout.apply(pattern), "", ""))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the default of a property is the empty container the base class hands back for a
     * container with no default of its own, on an optional property of a language that leaves such a
     * container null.
     */
    static boolean isImplicitContainerDefault(final ModelDescriptor descriptor, final CodegenProperty prop) {
        return descriptor.skipsImplicitContainerDefaults() && prop.isContainer
                && !prop.required && !Boolean.TRUE.equals(prop.vendorExtensions.get("containerDefault"));
    }

    /**
     * A union that is a type alias has no constructor, so the default of a field of that type is the
     * branch literal itself and not {@code new Union(literal)}; null when nothing is to unwrap.
     */
    @Nullable
    static String unwrappedAliasDefault(final DecidedModel.Field field) {
        final String text = field.defaultText();
        final Shape shape = field.shape();
        if (text == null || shape == null || !shape.unionAlias()) {
            return null;
        }
        final String prefix = "new " + shape.refName() + "(";
        return text.startsWith(prefix) && text.endsWith(")")
                ? text.substring(prefix.length(), text.length() - 1) : null;
    }
}
