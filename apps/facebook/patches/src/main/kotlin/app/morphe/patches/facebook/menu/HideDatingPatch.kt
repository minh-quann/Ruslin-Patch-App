package app.morphe.patches.facebook.menu

import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patches.facebook.feed.aidetected.EXTENSION_CLASSES
import app.morphe.patches.facebook.misc.extension.EXTENSION_PACKAGE
import app.morphe.patches.facebook.misc.extension.enableStatus
import app.morphe.patches.facebook.navigation.tabbar.tabBarFilterPatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.util.findMutableMethodOf

@Suppress("unused")
val hideDatingPatch = bytecodePatch(
    name = "Hide Dating",
    description = "Ẩn Hẹn hò trên thanh điều hướng và trong lối tắt Menu.",
    default = true,
) {
    category("Navigation")
    dependsOn(tabBarFilterPatch)
    compatibleWith(*AppCompatibilities.facebook())
    execute {
        val folder = folderSectionBuilders(
            classDefByStrings(FOLDER_SECTION, StringComparisonType.EQUALS)
                .filterNot { it.type.startsWith(EXTENSION_CLASSES) },
        ).singleOrNull() ?: throw PatchException("Hide Dating: expected one bookmarks folder builder")
        val read = bookmarkListRead(folder) ?: throw PatchException("Hide Dating: missing bookmark list")
        mutableClassDefBy(folder.definingClass).findMutableMethodOf(folder).passListThrough(
            read.index, read.register,
            "$EXTENSION_PACKAGE/menu/MenuShortcuts;->withoutDating(Ljava/util/List;)Ljava/util/List;",
        )
        enableStatus("hideDating")
    }
}
