package com.ikko.aura.ui.icons

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.ikko.aura.R

/** The `namespace` of the app (the package the manifest's launcher entries are named in), whatever the build's application id is. */
private const val NAMESPACE = "com.ikko.aura"

/**
 * The icons of the app: each is a launcher entry (an `activity-alias` of the manifest), one of them enabled at a time. The entries are named "Wisp...": the
 * nine of Opal had other names, so no state kept for them (a disabled entry) can leave the app without one.
 */
enum class AppIcon(
    val alias: String,
    @StringRes val label: Int,
    @DrawableRes val preview: Int,
) {
    VioletNuit("WispVioletNuit", R.string.icon_violet_nuit, R.drawable.icon_preview_violet_nuit),
    Emeraude("WispEmeraude", R.string.icon_emeraude, R.drawable.icon_preview_emeraude),
    BordeauxRose("WispBordeauxRose", R.string.icon_bordeaux_rose, R.drawable.icon_preview_bordeaux_rose),
    BleuAbysse("WispBleuAbysse", R.string.icon_bleu_abysse, R.drawable.icon_preview_bleu_abysse),
    AmbreBrule("WispAmbreBrule", R.string.icon_ambre_brule, R.drawable.icon_preview_ambre_brule),
    IndigoOr("WispIndigoOr", R.string.icon_indigo_or, R.drawable.icon_preview_indigo_or),
    PetroleCorail("WispPetroleCorail", R.string.icon_petrole_corail, R.drawable.icon_preview_petrole_corail),
    PruneCitron("WispPruneCitron", R.string.icon_prune_citron, R.drawable.icon_preview_prune_citron),
    Saphir("WispSaphir", R.string.icon_saphir, R.drawable.icon_preview_saphir),
    EmeraudeProfond("WispEmeraudeProfond", R.string.icon_emeraude_profond, R.drawable.icon_preview_emeraude_profond),
    Rubis("WispRubis", R.string.icon_rubis, R.drawable.icon_preview_rubis),
    AmbreProfond("WispAmbreProfond", R.string.icon_ambre_profond, R.drawable.icon_preview_ambre_profond),
    Amethyste("WispAmethyste", R.string.icon_amethyste, R.drawable.icon_preview_amethyste),
    Turquoise("WispTurquoise", R.string.icon_turquoise, R.drawable.icon_preview_turquoise),
    Magenta("WispMagenta", R.string.icon_magenta, R.drawable.icon_preview_magenta),
    OrAntique("WispOrAntique", R.string.icon_or_antique, R.drawable.icon_preview_or_antique);

    companion object {
        /** The one enabled in the manifest. */
        val Default = VioletNuit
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
