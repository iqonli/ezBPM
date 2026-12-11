package com.iqonli.ezbpm;

import android.content.Context;
import android.graphics.drawable.Drawable;

/** Same system-first lookup as ezCD; callers keep their existing tint. */
final class UiIcons {
    private UiIcons() {}
    static Drawable get(Context context, int fallback) {
        String name = context.getResources().getResourceEntryName(fallback);
        String system = switch (name) {
            case "ic_settings" -> "ic_settings_material";
            case "ic_back" -> "ic_ab_back_material";
            case "ic_undo" -> "ic_menu_undo_material";
            case "ic_redo" -> "ic_menu_redo_material";
            case "ic_edit" -> "ic_menu_edit_material";
            case "ic_add" -> "ic_input_add_material";
            case "ic_copy" -> "ic_menu_copy_material";
            case "ic_delete", "ic_delete_fab" -> "ic_menu_delete_material";
            case "ic_check_box" -> "btn_check_on_material";
            case "ic_check_box_outline_blank" -> "btn_check_off_material";
            case "ic_select_all" -> "ic_menu_selectall_material";
            case "ic_deselect_all" -> "ic_deselect_all_material";
            case "ic_drag" -> "ic_drag_handle_material";
            case "ic_swap_horiz" -> "ic_swap_horiz_material";
            case "ic_play" -> "ic_media_play_material";
            case "ic_stop" -> "ic_media_stop_material";
            case "ic_slide" -> "ic_commit_material";
            default -> "";
        };
        int id = system.isEmpty() ? 0 : context.getResources().getIdentifier(system,"drawable","android");
        Drawable drawable = null;
        if (id != 0) {
            try { drawable = context.getDrawable(id); }
            catch (android.content.res.Resources.NotFoundException ignored) { /* use bundled icon */ }
        }
        if (drawable == null) drawable = context.getDrawable(fallback);
        if (drawable == null) throw new IllegalArgumentException("图标不存在：" + name);
        return drawable.mutate();
    }
}
