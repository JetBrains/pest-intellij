package com.pestphp.pest;

import com.intellij.ui.IconManager;
import org.jetbrains.annotations.NotNull;

import javax.swing.*;

/**
 * NOTE THIS FILE IS AUTO-GENERATED
 * DO NOT EDIT IT BY HAND, run "Generate icon classes" configuration instead
 */
public final class PestIcons {
  private static @NotNull Icon load(@NotNull String path, int cacheKey, int flags) {
    return IconManager.getInstance().loadRasterizedIcon(path, PestIcons.class.getClassLoader(), cacheKey, flags);
  }
  /** 16x16 */ public static final @NotNull Icon Config = load("config.svg", 710701582, 66);
  /** 16x16 */ public static final @NotNull Icon Dataset = load("dataset.svg", -1986461428, 66);
  /** 16x16 */ public static final @NotNull Icon File = load("file.svg", -1158724446, 66);
  /** 16x16 */ public static final @NotNull Icon Logo = load("logo.svg", -2116012898, 66);

  public static final class METAINF {
    /** 16x16 */ public static final @NotNull Icon PluginIcon = load("META-INF/pluginIcon.svg", 1914567053, 64);
  }

  /** 16x16 */ public static final @NotNull Icon Run = load("run.svg", -452832596, 66);
  /** 16x16 */ public static final @NotNull Icon RunWithMutate = load("runWithMutate.svg", 226904416, 66);
}
