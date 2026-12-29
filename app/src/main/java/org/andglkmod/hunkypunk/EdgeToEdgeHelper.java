/*
    Copyright © 2026 Son of Hunky Punk Contributors

    This file is part of Hunky Punk.

    Hunky Punk is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Hunky Punk is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with Hunky Punk.  If not, see <http://www.gnu.org/licenses/>.
*/

package org.andglkmod.hunkypunk;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Helper for edge-to-edge layout with system bar, display cutout, and IME insets
 * so status bars and Android navigation buttons do not cover app content.
 */
final class EdgeToEdgeHelper {
    private EdgeToEdgeHelper() {
    }

    static void enable(@NonNull Activity activity, boolean lightSystemBars) {
        Window window = activity.getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
        }

        applyTransparentSystemBars(window, lightSystemBars);

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(lightSystemBars);
        controller.setAppearanceLightNavigationBars(lightSystemBars);
    }

    @SuppressWarnings("deprecation")
    private static void applyTransparentSystemBars(@NonNull Window window, boolean lightSystemBars) {
        if (Build.VERSION.SDK_INT < 35) {
            if (!lightSystemBars || Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.setStatusBarColor(Color.TRANSPARENT);
            }
            if (!lightSystemBars || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                window.setNavigationBarColor(Color.TRANSPARENT);
            }
        }
    }

    /**
     * Applies system bar and display cutout padding (and optionally IME padding)
     * to a single root container so its children stay inside the safe area.
     */
    static void applySystemBarsPadding(@NonNull View container, boolean includeIme) {
        final int initialLeft = container.getPaddingLeft();
        final int initialTop = container.getPaddingTop();
        final int initialRight = container.getPaddingRight();
        final int initialBottom = container.getPaddingBottom();
        final int typeMask = WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout()
                | (includeIme ? WindowInsetsCompat.Type.ime() : 0);

        ViewCompat.setOnApplyWindowInsetsListener(container, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(typeMask);
            v.setPadding(
                    initialLeft + insets.left,
                    initialTop + insets.top,
                    initialRight + insets.right,
                    initialBottom + insets.bottom
            );
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(container);
    }

    /**
     * Extends a top bar's background behind the status bar and horizontal cutouts
     * while padding its content inside the safe area, and pads the bottom and middle
     * views away from navigation bars and cutouts.
     */
    static void applyInsets(
            @NonNull View root,
            @Nullable View topBar,
            @Nullable View bottomView,
            @NonNull View... middleViews) {
        final int[] topPad = topBar != null ? capturePadding(topBar) : null;
        final int[] bottomPad = bottomView != null ? capturePadding(bottomView) : null;
        final int[][] middlePads = new int[middleViews.length][];
        for (int i = 0; i < middleViews.length; i++) {
            middlePads[i] = capturePadding(middleViews[i]);
        }

        final int typeMask = WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout();

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(typeMask);
            if (topBar != null) {
                topBar.setPadding(
                        topPad[0] + insets.left,
                        topPad[1] + insets.top,
                        topPad[2] + insets.right,
                        topPad[3]
                );
            }
            for (int i = 0; i < middleViews.length; i++) {
                int[] pad = middlePads[i];
                middleViews[i].setPadding(
                        pad[0] + insets.left,
                        pad[1],
                        pad[2] + insets.right,
                        pad[3]
                );
            }
            if (bottomView != null) {
                bottomView.setPadding(
                        bottomPad[0] + insets.left,
                        bottomPad[1],
                        bottomPad[2] + insets.right,
                        bottomPad[3] + insets.bottom
                );
            }
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private static int[] capturePadding(@NonNull View view) {
        return new int[]{
                view.getPaddingLeft(),
                view.getPaddingTop(),
                view.getPaddingRight(),
                view.getPaddingBottom()
        };
    }
}
