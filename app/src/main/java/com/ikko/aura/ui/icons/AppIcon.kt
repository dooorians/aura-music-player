package com.ikko.aura.ui.icons

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.ikko.aura.R

/** The `namespace` of the app (the package the manifest's launcher entries are named in), whatever the build's application id is. */
private const val NAMESPACE = "com.ikko.aura"

/** The icons of the app: each is a launcher entry (an `activity-alias` of the manifest), one of them enabled at a time. */
enum class AppIcon(
    val alias: String,
    @StringRes val label: Int,
    @DrawableRes val preview: Int,
) {
    BleuNuit("IconBleuNuit", R.string.icon_bleu_nuit, R.drawable.icon_preview_bleu_nuit),
    Bordeaux("IconBordeaux", R.string.icon_bordeaux, R.drawable.icon_preview_bordeaux),
    BrunDore("IconBrunDore", R.string.icon_brun_dore, R.drawable.icon_preview_brun_dore),
    VioletNuit("IconVioletNuit", R.string.icon_violet_nuit, R.drawable.icon_preview_violet_nuit),
    VertProfond("IconVertProfond", R.string.icon_vert_profond, R.drawable.icon_preview_vert_profond),
    NoirFume("IconNoirFume", R.string.icon_noir_fume, R.drawable.icon_preview_noir_fume),
    Petrole("IconPetrole", R.string.icon_petrole, R.drawable.icon_preview_petrole),
    Prune("IconPrune", R.string.icon_prune, R.drawable.icon_preview_prune),
    Rouille("IconRouille", R.string.icon_rouille, R.drawable.icon_preview_rouille);

    companion object {
        /** The one enabled in the manifest. */
        val Default = BleuNuit
    }
}

object IconSwitcher {

    private fun component(context: Context, icon: AppIcon) = ComponentName(context.packageName, "$NAMESPACE.${icon.alias}")

    /** The icon that is on now. */
    fun current(context: Context): AppIcon {
        val pm = context.packageManager
        return AppIcon.entries.firstOrNull {
            when (pm.getComponentEnabledSetting(component(context, it))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it == AppIcon.Default
                else -> false
            }
        } ?: AppIcon.Default
    }

    /** Turns [icon] on and the others off (on first, so the app is never without a launcher entry). */
    fun apply(context: Context, icon: AppIcon) {
        val pm = context.packageManager
        pm.setComponentEnabledSetting(component(context, icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        AppIcon.entries.filter { it != icon }.forEach {
            pm.setComponentEnabledSetting(component(context, it), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        }
    }
}
