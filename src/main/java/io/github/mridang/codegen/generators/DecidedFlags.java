package io.github.mridang.codegen.generators;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.AbstractMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import javax.annotation.Nullable;

/**
 * The flags of a decided view by name, as blocks of one item or none: {@code
 * {{#vendorExtensions.decided.when.queryContent}}} prints its text when the view's {@code
 * queryContent()} is set. A name that the view has no flag of is an error, so a typo in a template
 * fails the render instead of printing nothing. A map among the views answers by key, and a key it
 * does not hold is a flag that is not set. A view that is null, because the schema has none, is left
 * out. A function answers by key too, for the data a language reads by its own rule.
 */
public final class DecidedFlags extends AbstractMap<String, List<Boolean>> {

  private final Object[] views;
  private final boolean negated;

  private DecidedFlags(@Nullable Object[] views, boolean negated) {
    this.views = java.util.Arrays.stream(views).filter(java.util.Objects::nonNull).toArray();
    this.negated = negated;
  }

  /**
   * The flags of a view, printed when they are set.
   *
   * @param views the decided views, which answer one flag each by name
   * @return the blocks by flag name
   */
  public static Map<String, List<Boolean>> when(@Nullable Object... views) {
    return new DecidedFlags(views, false);
  }

  /**
   * The flags of a view, printed when they are not set.
   *
   * @param views the decided views, which answer one flag each by name
   * @return the blocks by flag name
   */
  public static Map<String, List<Boolean>> unless(@Nullable Object... views) {
    return new DecidedFlags(views, true);
  }

  /**
   * The values of a view by name, as blocks of the one value or none, for a template that prints a
   * value only when the view has it.
   *
   * @param views the decided views, which answer one value each by name
   * @return the blocks by value name
   */
  public static Map<String, List<Object>> value(@Nullable Object... views) {
    final Object[] kept = java.util.Arrays.stream(views).filter(java.util.Objects::nonNull).toArray();
    return new AbstractMap<String, List<Object>>() {
      @Override
      public boolean containsKey(@Nullable Object key) {
        return key instanceof String;
      }

      @Override
      public List<Object> get(@Nullable Object key) {
        return OptionalBlock.of(resolve(kept, key));
      }

      @Override
      public Set<Map.Entry<String, List<Object>>> entrySet() {
        return Collections.emptySet();
      }
    };
  }

  @Override
  public boolean containsKey(@Nullable Object key) {
    return key instanceof String;
  }

  @Override
  public List<Boolean> get(@Nullable Object key) {
    return OptionalBlock.when(OptionalBlock.isSet(resolve(views, key)) != negated);
  }

  /**
   * The value a name has on the views: a method of a view, or a key of a map or lookup among them.
   *
   * @param views the views
   * @param key the name
   * @return the value, or null when it is not set
   */
  @Nullable
  static Object resolve(Object[] views, @Nullable Object key) {
    if (!(key instanceof String)) {
      throw new IllegalArgumentException("a flag is named by a text, not " + key);
    }
    Object found = null;
    Object owner = null;
    boolean keyed = false;
    for (final Object view : views) {
      if (view instanceof Map || view instanceof Function) {
        keyed = true;
        continue;
      }
      final Method flag = flagOf(view, (String) key);
      if (flag == null) {
        continue;
      }
      if (owner != null) {
        throw new IllegalArgumentException(
            "the flag " + key + " is on both " + name(owner) + " and " + name(view));
      }
      owner = view;
      found = invoke(flag, view);
    }
    if (owner == null && keyed) {
      for (final Object view : views) {
        if (view instanceof Map && ((Map<?, ?>) view).containsKey(key)) {
          found = ((Map<?, ?>) view).get(key);
          break;
        }
        if (view instanceof Function) {
          @SuppressWarnings("unchecked")
          final Function<String, Object> lookup = (Function<String, Object>) view;
          found = lookup.apply((String) key);
          break;
        }
      }
    } else if (owner == null) {
      throw new IllegalArgumentException(
          name(views.length == 0 ? "no view" : views[0]) + " has no flag named " + key);
    }
    return found;
  }


  /** The public methods looked up by name for each view class, a miss included. */
  private static final ClassValue<ConcurrentHashMap<String, Optional<Method>>> FLAGS =
      new ClassValue<>() {
        @Override
        protected ConcurrentHashMap<String, Optional<Method>> computeValue(Class<?> type) {
          return new ConcurrentHashMap<>();
        }
      };

  /**
   * The public no-argument method a view has under a name. It is looked up once for each class and
   * name, the miss included: a lookup that fails costs an exception with a stack trace, and a
   * template asks every view of a call about every flag.
   */
  @Nullable
  static Method flagOf(Object view, String key) {
    return FLAGS
        .get(view.getClass())
        .computeIfAbsent(key, name -> Optional.ofNullable(lookup(view.getClass(), name)))
        .orElse(null);
  }

  @Nullable
  private static Method lookup(Class<?> type, String key) {
    try {
      return type.getMethod(key);
    } catch (NoSuchMethodException e) {
      return null;
    }
  }

  @Nullable
  private static Object invoke(Method flag, Object view) {
    try {
      return flag.invoke(view);
    } catch (IllegalAccessException e) {
      throw new IllegalArgumentException(name(view) + " cannot be read for " + flag.getName(), e);
    } catch (InvocationTargetException e) {
      throw new IllegalStateException(e.getCause());
    }
  }

  private static String name(Object view) {
    return view.getClass().getSimpleName();
  }

  @Override
  public Set<Map.Entry<String, List<Boolean>>> entrySet() {
    return Collections.emptySet();
  }
}
