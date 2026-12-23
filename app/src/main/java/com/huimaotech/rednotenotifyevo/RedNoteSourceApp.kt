/*
 * SPDX-FileCopyrightText: 2026 huimao28 and RedNote Notify Evolution contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.huimaotech.rednotenotifyevo

/** Supported RedNote (小红书) source package metadata. */
object RedNoteSourceApp {
    const val PACKAGE_NAME = "com.xingin.xhs"
    const val DISPLAY_NAME = "小红书"
    const val SHORT_CODE = "xhs"
    const val DEFAULT_LAUNCHER_CLASS = "com.xingin.xhs.index.v2.IndexActivityV2"

    fun matchesPackage(packageName: String?): Boolean = packageName == PACKAGE_NAME
}
