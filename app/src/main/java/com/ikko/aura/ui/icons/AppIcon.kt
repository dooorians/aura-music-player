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
    AmethysteFlat("WispFlatAmethyste", R.string.icon_flat_amethyste, R.drawable.icon_preview_flat_amethyste),
    IndigoFlat("WispFlatIndigo", R.string.icon_flat_indigo, R.drawable.icon_preview_flat_indigo),
    BleuNuitFlat("WispFlatBleuNuit", R.string.icon_flat_bleu_nuit, R.drawable.icon_preview_flat_bleu_nuit),
    SarcelleFlat("WispFlatSarcelle", R.string.icon_flat_sarcelle, R.drawable.icon_preview_flat_sarcelle),
    EmeraudeFlat("WispFlatEmeraude", R.string.icon_flat_emeraude, R.drawable.icon_preview_flat_emeraude),
    AmbreFlat("WispFlatAmbre", R.string.icon_flat_ambre, R.drawable.icon_preview_flat_ambre),
    BordeauxFlat("WispFlatBordeaux", R.string.icon_flat_bordeaux, R.drawable.icon_preview_flat_bordeaux),
    PruneFlat("WispFlatPrune", R.string.icon_flat_prune, R.drawable.icon_preview_flat_prune),
    GraphiteFlat("WispFlatGraphite", R.string.icon_flat_graphite, R.drawable.icon_preview_flat_graphite),
    Amethyste3D("Wisp3dAmethyste", R.string.icon_3d_amethyste, R.drawable.icon_preview_3d_amethyste),
    Indigo3D("Wisp3dIndigo", R.string.icon_3d_indigo, R.drawable.icon_preview_3d_indigo),
    BleuNuit3D("Wisp3dBleuNuit", R.string.icon_3d_bleu_nuit, R.drawable.icon_preview_3d_bleu_nuit),
    Sarcelle3D("Wisp3dSarcelle", R.string.icon_3d_sarcelle, R.drawable.icon_preview_3d_sarcelle),
    Emeraude3D("Wisp3dEmeraude", R.string.icon_3d_emeraude, R.drawable.icon_preview_3d_emeraude),
    Ambre3D("Wisp3dAmbre", R.string.icon_3d_ambre, R.drawable.icon_preview_3d_ambre),
    Bordeaux3D("Wisp3dBordeaux", R.string.icon_3d_bordeaux, R.drawable.icon_preview_3d_bordeaux),
    Prune3D("Wisp3dPrune", R.string.icon_3d_prune, R.drawable.icon_preview_3d_prune),
    Graphite3D("Wisp3dGraphite", R.string.icon_3d_graphite, R.drawable.icon_preview_3d_graphite);

    companion object {
        /** The one enabled in the manifest. */
        val Default = AmethysteFlat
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
