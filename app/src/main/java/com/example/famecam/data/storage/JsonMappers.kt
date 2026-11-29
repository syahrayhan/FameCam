package com.example.famecam.data.storage

import com.example.famecam.domain.model.AfMode
import com.example.famecam.domain.model.AspectMaskOption
import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.CameraSettings
import com.example.famecam.domain.model.CaptureFormat
import com.example.famecam.domain.model.CompositionGuide
import com.example.famecam.domain.model.FilmAspectRatio
import com.example.famecam.domain.model.FilmCaptureMode
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.GridMode
import com.example.famecam.domain.model.HistogramMode
import com.example.famecam.domain.model.MeteringMode
import com.example.famecam.domain.model.NormalizedPoint
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.model.ProSetup
import com.example.famecam.domain.model.ProToolsConfig
import com.example.famecam.domain.model.VolumeKeyAction
import com.example.famecam.domain.model.WbPreset
import org.json.JSONArray
import org.json.JSONObject

/** Hand-written org.json mappers (no reflection/codegen dependency). Tolerant of missing keys. */
internal object JsonMappers {

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    // region FilmRecipe

    fun FilmRecipe.toJson(): JSONObject = JSONObject()
        .put("filmId", filmId)
        .put("presetId", presetId ?: JSONObject.NULL)
        .put("lut", lut).put("bloom", bloom).put("grain", grain).put("fade", fade)
        .put("vignette", vignette).put("exposure", exposure).put("contrast", contrast)
        .put("warmth", warmth).put("saturation", saturation)

    fun recipeFromJson(o: JSONObject): FilmRecipe {
        val d = FilmRecipe()
        return FilmRecipe(
            filmId = o.optString("filmId", d.filmId),
            presetId = o.optStringOrNull("presetId"),
            lut = o.optInt("lut", d.lut),
            bloom = o.optInt("bloom", d.bloom),
            grain = o.optInt("grain", d.grain),
            fade = o.optInt("fade", d.fade),
            vignette = o.optInt("vignette", d.vignette),
            exposure = o.optInt("exposure", d.exposure),
            contrast = o.optInt("contrast", d.contrast),
            warmth = o.optInt("warmth", d.warmth),
            saturation = o.optInt("saturation", d.saturation)
        )
    }

    // endregion

    // region FilmSimulation (custom presets)

    fun FilmSimulation.toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("code", code)
        .put("isCustom", isCustom).put("isMono", isMono)
        .put("swatchStart", swatchStartHex).put("swatchEnd", swatchEndHex)
        .put("baseFilmId", baseFilmId)
        .put("recipe", recipe.toJson())

    fun simulationFromJson(o: JSONObject): FilmSimulation? {
        val id = o.optStringOrNull("id") ?: return null
        val recipe = o.optJSONObject("recipe")?.let(::recipeFromJson) ?: return null
        val baseId = o.optString("baseFilmId", recipe.filmId)
        val base = BuiltInFilmSimulations.byId(baseId)
        return FilmSimulation(
            id = id,
            label = o.optString("label", "Custom"),
            code = o.optString("code", "FX"),
            isCustom = o.optBoolean("isCustom", true),
            isMono = o.optBoolean("isMono", base.isMono),
            swatchStartHex = o.optLong("swatchStart", base.swatchStartHex),
            swatchEndHex = o.optLong("swatchEnd", base.swatchEndHex),
            baseFilmId = base.id,
            grade = base.grade,
            recipe = recipe
        )
    }

    // endregion

    // region ProToolsConfig / ProSetup

    private fun NormalizedPoint.toJson() = JSONObject().put("x", x.toDouble()).put("y", y.toDouble())
    private fun pointFromJson(o: JSONObject?, d: NormalizedPoint) =
        if (o == null) d else NormalizedPoint(o.optDouble("x", d.x.toDouble()).toFloat(), o.optDouble("y", d.y.toDouble()).toFloat())

    fun ProToolsConfig.toJson(): JSONObject = JSONObject()
        .put("guide", guide.name)
        .put("guideFlipH", guideFlipH).put("guideFlipV", guideFlipV).put("guideFlipDiag", guideFlipDiag)
        .put("guideColor", guideColorHex).put("guideOpacity", guideOpacity.toDouble())
        .put("aspectMask", aspectMask.name)
        .put("isoAuto", isoAuto).put("shutterAuto", shutterAuto)
        .put("wbPreset", wbPreset.id).put("wbKelvin", wbKelvin).put("wbTint", wbTint)
        .put("aeAfLock", aeAfLock).put("splitMetering", splitMetering)
        .put("splitFocus", splitFocus.toJson()).put("splitMeter", splitMeter.toJson())
        .put("afMode", afMode.name).put("manualFocus", manualFocus)
        .put("focusPeaking", focusPeaking).put("peakStrength", peakStrength)
        .put("peakColor", peakColorHex).put("focusLoupe", focusLoupe)
        .put("histogramMode", histogramMode.name).put("zebra", zebra).put("shadowClip", shadowClip)
        .put("metering", metering.name).put("virtualHorizon", virtualHorizon).put("flatLevel", flatLevel)
        .put("rollOffset", rollOffset.toDouble()).put("pitchOffset", pitchOffset.toDouble())
        .put("aebShots", aebShots).put("intervalOn", intervalOn).put("intervalSec", intervalSec)

    fun proConfigFromJson(o: JSONObject): ProToolsConfig {
        val d = ProToolsConfig()
        return ProToolsConfig(
            guide = CompositionGuide.fromName(o.optStringOrNull("guide")),
            guideFlipH = o.optBoolean("guideFlipH", d.guideFlipH),
            guideFlipV = o.optBoolean("guideFlipV", d.guideFlipV),
            guideFlipDiag = o.optBoolean("guideFlipDiag", d.guideFlipDiag),
            guideColorHex = o.optLong("guideColor", d.guideColorHex),
            guideOpacity = o.optDouble("guideOpacity", d.guideOpacity.toDouble()).toFloat(),
            aspectMask = AspectMaskOption.fromName(o.optStringOrNull("aspectMask")),
            isoAuto = o.optBoolean("isoAuto", d.isoAuto),
            shutterAuto = o.optBoolean("shutterAuto", d.shutterAuto),
            wbPreset = WbPreset.fromId(o.optStringOrNull("wbPreset")),
            wbKelvin = o.optInt("wbKelvin", d.wbKelvin),
            wbTint = o.optInt("wbTint", d.wbTint),
            aeAfLock = o.optBoolean("aeAfLock", d.aeAfLock),
            splitMetering = o.optBoolean("splitMetering", d.splitMetering),
            splitFocus = pointFromJson(o.optJSONObject("splitFocus"), d.splitFocus),
            splitMeter = pointFromJson(o.optJSONObject("splitMeter"), d.splitMeter),
            afMode = AfMode.fromName(o.optStringOrNull("afMode")),
            manualFocus = o.optInt("manualFocus", d.manualFocus),
            focusPeaking = o.optBoolean("focusPeaking", d.focusPeaking),
            peakStrength = o.optInt("peakStrength", d.peakStrength),
            peakColorHex = o.optLong("peakColor", d.peakColorHex),
            focusLoupe = o.optInt("focusLoupe", d.focusLoupe),
            histogramMode = HistogramMode.fromName(o.optStringOrNull("histogramMode")),
            zebra = o.optBoolean("zebra", d.zebra),
            shadowClip = o.optBoolean("shadowClip", d.shadowClip),
            metering = MeteringMode.fromName(o.optStringOrNull("metering")),
            virtualHorizon = o.optBoolean("virtualHorizon", d.virtualHorizon),
            flatLevel = o.optBoolean("flatLevel", d.flatLevel),
            rollOffset = o.optDouble("rollOffset", 0.0).toFloat(),
            pitchOffset = o.optDouble("pitchOffset", 0.0).toFloat(),
            aebShots = o.optInt("aebShots", d.aebShots),
            intervalOn = o.optBoolean("intervalOn", d.intervalOn),
            intervalSec = o.optInt("intervalSec", d.intervalSec)
        )
    }

    fun ProSetup.toJson(): JSONObject = JSONObject()
        .put("id", id).put("label", label).put("builtIn", builtIn)
        .put("description", description).put("config", config.toJson())

    fun proSetupFromJson(o: JSONObject): ProSetup? {
        val id = o.optStringOrNull("id") ?: return null
        return ProSetup(
            id = id,
            label = o.optString("label", "Setup"),
            builtIn = o.optBoolean("builtIn", false),
            description = o.optString("description", ""),
            config = o.optJSONObject("config")?.let(::proConfigFromJson) ?: ProToolsConfig()
        )
    }

    // endregion

    // region CameraSettings

    fun CameraSettings.toJson(): JSONObject = JSONObject()
        .put("grid", grid.name).put("horizon", horizon).put("histogram", histogram)
        .put("defaultOptics", defaultOptics.id).put("captureFormat", captureFormat.name)
        .put("ultraHdr", ultraHdr).put("topShot", topShot).put("volumeKeyAction", volumeKeyAction.name)
        .put("shutterSound", shutterSound).put("locationTagging", locationTagging)
        .put("preserveSettings", preserveSettings).put("haptics", haptics)

    fun settingsFromJson(o: JSONObject): CameraSettings {
        val d = CameraSettings()
        return CameraSettings(
            grid = GridMode.entries.firstOrNull { it.name == o.optStringOrNull("grid") } ?: d.grid,
            horizon = o.optBoolean("horizon", d.horizon),
            histogram = o.optBoolean("histogram", d.histogram),
            defaultOptics = OpticalGlass.fromId(o.optStringOrNull("defaultOptics")),
            captureFormat = CaptureFormat.fromName(o.optStringOrNull("captureFormat")),
            ultraHdr = o.optBoolean("ultraHdr", d.ultraHdr),
            topShot = o.optBoolean("topShot", d.topShot),
            volumeKeyAction = VolumeKeyAction.fromName(o.optStringOrNull("volumeKeyAction")),
            shutterSound = o.optBoolean("shutterSound", d.shutterSound),
            locationTagging = o.optBoolean("locationTagging", d.locationTagging),
            preserveSettings = o.optBoolean("preserveSettings", d.preserveSettings),
            haptics = o.optBoolean("haptics", d.haptics)
        )
    }

    // endregion

    // region FilmPhoto

    fun FilmPhoto.toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("renderedUri", renderedUri)
        .put("originalPath", originalPath ?: JSONObject.NULL)
        .put("width", width).put("height", height).put("mode", mode.name)
        .put("filmId", filmId).put("presetId", presetId ?: JSONObject.NULL).put("code", code)
        .put("recipe", recipe.toJson()).put("optics", optics.id)
        .put("lensLabel", lensLabel).put("aperture", aperture).put("shutter", shutter).put("iso", iso)
        .put("wbKelvin", wbKelvin).put("ev", ev.toDouble()).put("afMode", afMode.name)
        .put("focusPeaking", focusPeaking).put("metering", metering.name).put("guide", guide.name)
        .put("aspect", aspect.name).put("format", format.name).put("favorite", favorite)
        .put("timestamp", timestampMillis)
        .put("aebBracketEv", aebBracketEv?.toDouble() ?: JSONObject.NULL)

    fun photoFromJson(o: JSONObject): FilmPhoto? {
        val id = o.optStringOrNull("id") ?: return null
        val uri = o.optStringOrNull("renderedUri") ?: return null
        val recipe = o.optJSONObject("recipe")?.let(::recipeFromJson) ?: FilmRecipe()
        return FilmPhoto(
            id = id,
            title = o.optString("title", "Untitled"),
            renderedUri = uri,
            originalPath = o.optStringOrNull("originalPath"),
            width = o.optInt("width", 0),
            height = o.optInt("height", 0),
            mode = FilmCaptureMode.entries.firstOrNull { it.name == o.optStringOrNull("mode") } ?: FilmCaptureMode.FILM,
            filmId = o.optString("filmId", recipe.filmId),
            presetId = o.optStringOrNull("presetId"),
            code = o.optString("code", "CC"),
            recipe = recipe,
            optics = OpticalGlass.fromId(o.optStringOrNull("optics")),
            lensLabel = o.optString("lensLabel", "35mm"),
            aperture = o.optString("aperture", "f/2.8"),
            shutter = o.optString("shutter", "1/250s"),
            iso = o.optString("iso", "100"),
            wbKelvin = o.optInt("wbKelvin", 5400),
            ev = o.optDouble("ev", 0.0).toFloat(),
            afMode = AfMode.fromName(o.optStringOrNull("afMode")),
            focusPeaking = o.optInt("focusPeaking", 0),
            metering = MeteringMode.fromName(o.optStringOrNull("metering")),
            guide = CompositionGuide.fromName(o.optStringOrNull("guide")),
            aspect = FilmAspectRatio.entries.firstOrNull { it.name == o.optStringOrNull("aspect") } ?: FilmAspectRatio.RATIO_4_3,
            format = CaptureFormat.fromName(o.optStringOrNull("format")),
            favorite = o.optBoolean("favorite", false),
            timestampMillis = o.optLong("timestamp", 0L),
            aebBracketEv = if (o.has("aebBracketEv") && !o.isNull("aebBracketEv")) o.optDouble("aebBracketEv").toFloat() else null
        )
    }

    // endregion

    inline fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T?): List<T> {
        val out = ArrayList<T>(length())
        for (i in 0 until length()) {
            val obj = optJSONObject(i) ?: continue
            transform(obj)?.let(out::add)
        }
        return out
    }

    fun <T> List<T>.toJsonArray(toJson: (T) -> JSONObject): JSONArray =
        JSONArray().also { arr -> forEach { arr.put(toJson(it)) } }
}
