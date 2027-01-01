/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.senior

import android.content.Context
import android.content.res.Configuration

/**
 * The senior screens already use very large base typography (22-36sp). Android allows a system
 * font scale up to 2x, which makes fixed-height controls unreadable (clipped labels) on phones
 * where the font size is set to maximum. Cap the effective font scale at 1.3x so text remains
 * larger than default while the senior layouts keep fitting and stay readable.
 */
object SeniorFontScale {
    const val MAX_FONT_SCALE = 1.3f

    fun wrap(base: Context): Context {
        val config = Configuration(base.resources.configuration)
        if (config.fontScale <= MAX_FONT_SCALE + 0.001f) return base
        config.fontScale = MAX_FONT_SCALE
        return base.createConfigurationContext(config)
    }
}
