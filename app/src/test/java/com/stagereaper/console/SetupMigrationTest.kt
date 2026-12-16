package com.stagereaper.console

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v7.1 (Frente 4) — backups da V7.0 continuam restaurando: presets com marca/modelo ("Direto Momix", "Mic S25",
 * variações com XR12/X12) viram os rótulos neutros, sem perder o ajuste; perfil antigo sem Setup abre vazio.
 */
class SetupMigrationTest {
    @Test
    fun legacyPresetNamesMigrate() {
        assertEquals(MixerPresetNames.DIRECT, MixerPresetNames.migrate("Direto Momix"))
        assertEquals(MixerPresetNames.DIRECT, MixerPresetNames.migrate("Direto Joyo Momix"))
        assertEquals(MixerPresetNames.DIRECT, MixerPresetNames.migrate("Direto XR12"))
        assertEquals(MixerPresetNames.DIRECT, MixerPresetNames.migrate("Mesa X12"))
        assertEquals(MixerPresetNames.PHONE_MIC, MixerPresetNames.migrate("Mic S25"))
        assertEquals(MixerPresetNames.PHONE_MIC, MixerPresetNames.migrate("mic s25 ultra"))
        // nomes atuais e do usuário ficam
        for (n in MixerPresetNames.ALL) assertEquals(n, MixerPresetNames.migrate(n))
        assertEquals("Flat / Neutro", MixerPresetNames.migrate("Flat / Neutro"))
        assertEquals(MixerPresetNames.DIRECT, MixerPresetNames.migrate(null))
        assertEquals(MixerPresetNames.DIRECT, MixerPresetNames.migrate("  "))
        // nenhum preset novo carrega marca/modelo
        assertTrue(MixerPresetNames.ALL.none { Regex("(?i)momix|joyo|s25|xr12|x12").containsMatchIn(it) })
    }

    @Test
    fun v70WorkspaceJsonRestores() {
        // Trecho real do formato v12 (V7.0): perfil sem "setup" e mixer com o preset antigo
        val v70 = """{"version":12,"profile":{"name":"Leandro","instrument":"Guitarra","tuningNotes":""},
            "mixerState":{"masterVolume":1.0,"activePreset":"Direto Momix","inputGainDb":0,"eqLowDb":0,"eqMidDb":0,
            "eqHighDb":0,"hpfEnabled":false,"gateEnabled":false,"compEnabled":false,"limiterEnabled":true},
            "bands":[],"activeBandId":"","recordingsMeta":[]}"""
        val ws = StageWorkspace.fromJsonString(v70)
        assertEquals("Leandro", ws.profile.name)
        assertEquals(GearSetup(), ws.profile.setup)
        assertEquals(MixerPresetNames.DIRECT, ws.mixerState.activePreset)
        val mic = MixerState.fromJson(JSONObject("""{"activePreset":"Mic S25","inputGainDb":3}"""))
        assertEquals(MixerPresetNames.PHONE_MIC, mic.activePreset)
        assertEquals(3f, mic.inputGainDb, 0f)
    }

    @Test
    fun setupRoundTripsThroughBackup() {
        val setup = GearSetup("Celular do palco", "Minha interface 2x2", "Mesa canais 11-12", "In-ear", "Guitarra", "cabo Y: L = click")
        val ws = StageWorkspace(profile = MusicianProfile(name = "X", setup = setup))
        val back = StageWorkspace.fromJsonString(ws.toJsonString())
        assertEquals(setup, back.profile.setup)
        // campos longos/estranhos são aparados, nunca derrubam a restauração
        val weird = GearSetup.fromJson(JSONObject().put("deviceNickname", "a".repeat(500)).put("notes", 42))
        assertEquals(120, weird.deviceNickname.length)
        assertEquals("42", weird.notes)
    }

    @Test
    fun gearLabelsHaveNoHardcodedBrand() {
        GearLabels.setup = GearSetup()
        assertEquals("Interface USB", GearLabels.usbName("", "SM-S931B"))
        assertEquals("Interface USB", GearLabels.usbName("SM-S931B", "SM-S931B")) // rota USB devolvendo o modelo do celular
        assertEquals("USB Audio CODEC", GearLabels.usbName("USB Audio CODEC", "SM-S931B"))
        // V7.5: sem USB a entrada é o próprio aparelho cadastrado (antes "Mic do aparelho")
        assertEquals("SM-S931B", GearLabels.inputLabel(false, "USB Audio CODEC", "SM-S931B"))
        GearLabels.setup = GearSetup(usbInterfaceNickname = "Interface da banda")
        assertEquals("Interface da banda", GearLabels.usbName("USB Audio CODEC", null))
        GearLabels.setup = GearSetup()
    }

    @Test
    fun recCaptureSettingsJson() {
        val s = StageRecPrefs.Settings.fromJson(StageRecPrefs.Settings(StageRecPrefs.MODE_MIXED, 0.3f, 0.7f).toJson())
        assertEquals(StageRecPrefs.MODE_MIXED, s.mode)
        assertEquals(0.3f, s.reverbMix, 1e-6f)
        // backup da V7.0 (sem o campo) ou valor estranho → padrão Áudio Puro
        assertEquals(StageRecPrefs.MODE_PURE, StageRecPrefs.Settings.fromJson(null).mode)
        val bad = StageRecPrefs.Settings.fromJson(JSONObject().put("mode", "???").put("reverbMix", 9.0))
        assertEquals(StageRecPrefs.MODE_PURE, bad.mode)
        assertEquals(1f, bad.reverbMix, 0f)
    }
}
