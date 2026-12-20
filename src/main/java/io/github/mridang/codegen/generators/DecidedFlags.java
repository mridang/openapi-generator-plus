package io.github.mridang.codegen.generators;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.AbstractMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The flags of a decided view by name, as blocks of one item or none: {@code
 * {{#vendorExtensions.decided.when.queryContent}}} prints its text when the view's {@code
 * queryContent()} is set. A name that the view has no flag of is an error, so a typo in a template
 * fails the render instead of printing nothing.
 */
public final class DecidedFlags extends AbstractMap<String, List<Boolean>> {

  private final Object view;
  private final boolean negated;

  private DecidedFlags(Object view, boolean negated) {
    this.view = view;
    this.negated = negated;
  }

  /**
   * The flags of a view, printed when they are set.
   *
   * @param view the decided view
   * @return the blocks by flag name
   */
  public static Map<String, List<Boolean>> when(Object view) {
    return new DecidedFlags(view, false);
  }

  /**
   * The flags of a view, printed when they are not set.
   *
   * @param view the decided view
   * @return the blocks by flag name
   */
  public static Map<String, List<Boolean>> unless(Object view) {
    return new DecidedFlags(view, true);
  }

  @Override
  public boolean containsKey(@Nullable Object key) {
    return key instanceof String;
  }

  @Override
  public List<Boolean> get(@Nullable Object key) {
    if (!(key instanceof String)) {
      throw new IllegalArgumentException("a flag is named by a text, not " + key);
    }
    try {
      final Method flag = view.getClass().getMethod((String) key);
      return OptionalBlock.when(OptionalBlock.isSet(flag.invoke(view)) != negated);
    } catch (NoSuchMethodException | IllegalAccessException e) {
      throw new IllegalArgumentException(
          view.getClass().getSimpleName() + " has no flag named " + key, e);
    } catch (InvocationTargetException e) {
      throw new IllegalStateException(e.getCause());
    }
  }

  @Override
  public Set<Map.Entry<String, List<Boolean>>> entrySet() {
    return Collections.emptySet();
  }
}
