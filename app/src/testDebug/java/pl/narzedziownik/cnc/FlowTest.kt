package pl.narzedziownik.cnc

import android.graphics.Bitmap
import android.graphics.Canvas
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import pl.narzedziownik.cnc.scan.ScannedCode
import pl.narzedziownik.cnc.ui.AppViewModel
import pl.narzedziownik.cnc.ui.HomeLayout
import pl.narzedziownik.cnc.ui.MachineMode
import pl.narzedziownik.cnc.ui.Screen
import pl.narzedziownik.cnc.ui.ScanState
import pl.narzedziownik.cnc.ui.ThemeMode
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Test
import org.junit.runner.RunWith

/** Przejście przez ekrany. Zmienna ZRZUTY wskazuje katalog na zrzuty ekranów. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w406dp-h904dp-night-480dpi")
class FlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    /** Scenariusze chodzą po kaflach, więc ustawiają je niezależnie od domyślnego układu. */
    @org.junit.Before fun startOnTiles() {
        ui.runOnUiThread { 
            val model = ViewModelProvider(ui.activity)[AppViewModel::class.java]
            model.switchLayout(HomeLayout.TILES)
            model.clearHistory()
            model.switchQuickAccess(false)
            model.switchSortGroups(false)
            model.switchStartOnLast(false)
        }
        ui.waitForIdle()
    }

    @Test fun quickAccessRemembersFunctionsAndTools() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        org.junit.Assume.assumeTrue(base != null && File(base, "taegutec_rowki.json").isFile)
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        listOf("karty_materialow.json", "taegutec_rowki.json").forEach { name ->
            ui.runOnUiThread { model.importCatalog { File(base, name).readText() } }
            ui.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        }
        // Bez zgody w ustawieniach nic nie jest zapamiętywane.
        repeat(3) { ui.runOnUiThread { model.openFromMenu(Screen.CALCULATORS) } }
        ui.runOnUiThread { model.openFromMenu(Screen.HOME) }
        assertEquals(emptyList<String>(), model.usage.quick)
        ui.runOnUiThread {
            model.switchQuickAccess(true)
            model.switchLayout(HomeLayout.GROUPS)
        }
        ui.onNodeWithText("Najczęściej").assertDoesNotExist()
        listOf(Screen.CALCULATORS, Screen.GROOVING, Screen.CALCULATORS, Screen.GROOVING).forEach {
            ui.runOnUiThread { model.openFromMenu(it) }
        }
        ui.runOnUiThread { model.openGroove(model.grooving.inserts.first { it.code == "TDC 2" }) }
        ui.waitForIdle()
        ui.runOnUiThread { model.openFromMenu(Screen.MATERIALS); model.materialQuery = "35NCD16" }
        ui.waitForIdle()
        ui.runOnUiThread { model.openFromMenu(Screen.HOME) }
        see("Najczęściej")
        see("TDC 2  (TaeguTec)")
        shot("szybki-dostep")
        tap("36NiCrMo16")
        assertEquals(Screen.MATERIALS, model.screen)
        back()
        tap("TDC 2  (TaeguTec)")
        assertEquals(Screen.GROOVING_TOOL, model.screen)
        back()
        ui.runOnUiThread { model.switchSortGroups(true) }
        ui.waitForIdle()
        assertEquals("Materiały i obliczenia", model.homeGroups.first().title)
        tap("Ustawienia: układ i wygląd")
        ui.onNodeWithText("Wyczyść historię", substring = true).performScrollTo()
        shot("szybki-ustawienia")
        ui.runOnUiThread { model.clearHistory(); model.clearCatalog() }
    }

    @Test fun millingModeChangesTheMenu() {
        val model = ViewModelProvider(ui.activity)[AppViewModel::class.java]
        ui.runOnUiThread { model.switchLayout(HomeLayout.GROUPS); model.switchMode(MachineMode.TURNING) }
        ui.waitForIdle()
        assertEquals("Toczenie i dobór", model.homeGroups.first().title)
        see("tryb: toczę")
        ui.runOnUiThread { model.switchMode(MachineMode.MILLING) }
        ui.waitForIdle()
        assertEquals("Frezowanie", model.homeGroups.first().title)
        see("tryb: frezuję")
        tap("Frezowanie")
        tap("Frezy palcowe")
        assertEquals(Screen.MILLING, model.screen)
        ui.runOnUiThread { model.openFromMenu(Screen.HOME); model.switchMode(MachineMode.TURNING) }
    }

    @Test fun groupsAreTheDefaultLayout() {
        assertEquals(HomeLayout.GROUPS, HomeLayout.saved(null))
        assertEquals(HomeLayout.TABS, HomeLayout.saved("TABS"))
    }

    private fun tap(text: String) = ui.onNodeWithText(text, substring = true).performScrollTo().performClick()
    private fun see(text: String) {
        ui.onAllNodesWithText(text, substring = true).onFirst().assertExists()
    }

    private fun back() {
        // Bez tego „wstecz” może wyprzedzić włączenie BackHandlera na nowym ekranie.
        ui.waitForIdle()
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    private fun shot(name: String) {
        val dir = System.getenv("ZRZUTY") ?: return
        ui.waitForIdle()
        ui.runOnUiThread {
            val view = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun screenshots() {
        shot("start")
        tap("Kształty płytek")
        shot("ksztalty")
        back()
        tap("Dekoder cech")
        ui.onNodeWithTag("cecha").performTextInput("CCMT09T304")
        shot("dekoder")
    }

    private fun theme(name: String) {
        ui.onNodeWithContentDescription("Zmień motyw").performClick()
        ui.onNodeWithText(name, substring = true).performClick()
        ui.waitForIdle()
    }

    @Test fun themesSwitchAndAreRemembered() {
        theme("Jasny")
        shot("jasny")
        theme("Wysoki kontrast")
        shot("kontrast")
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        assertEquals(ThemeMode.CONTRAST, model.theme)
        // Nowy model (jak po ponownym uruchomieniu) odczytuje zapisany motyw. Bierzemy aplikację modelu,
        // bo fabryka ViewModeli w testach pamięta obiekt aplikacji z pierwszego testu.
        val restarted = ui.runOnUiThread { AppViewModel(model.getApplication()) }
        assertEquals(ThemeMode.CONTRAST, restarted.theme)
        theme("Ciemny")
        assertEquals(ThemeMode.DARK, model.theme)
    }

    @Test fun catalogImportSearchAndMatching() {
        tap("Oprawka ↔ płytka")
        val data = """{"maker":"Test","source":"t.pdf",
            "holders":[{"code":"PCLNR 2525M 12","SSC":"12","MIID":"CNMG 12 04 08","page":1}],
            "inserts":[{"code":"CNMG 12 04 04-AA","SSC":"12","page":3,"grades":[{"iso":"P","grade":"G1","first":true}]}]}"""
        ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java].importCatalog { data } }
        ui.waitUntil(10_000) { ui.onAllNodesWithText("W bazie: 1", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("szukaj").performTextInput("pclnr")
        tap("PCLNR 2525M 12")
        see("Pasujące płytki (1)")
        shot("katalog")
        tap("CNMG 12 04 04-AA")
        see("G1 (pierwszy wybór)")
        see("Pasujące oprawki (1)")
        back()
        see("Pasujące płytki (1)")
        back()
        see("W bazie: 1")
    }

    @Test fun wizardShowsCatalogSpeedWithSource() {
        val data = """{"kind":"speeds","sources":{"Iscar":"t.pdf"},"rows":[
            {"maker":"Iscar","iso":"P","group":"6","material":"Stal testowa","grade":"G1","min":100,"max":200,"page":9}]}"""
        ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java].importCatalog { data } }
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) {
            // Wynik wczytywania wraca na główny wątek, który w testach trzeba popchnąć.
            shadowOf(Looper.getMainLooper()).idle()
            !model.speeds.isEmpty
        }
        tap("Kreator narzędzia")
        tap("Toczenie i wytaczanie")
        tap("Zewnątrz")
        tap("P – Stal")
        tap("Wałek i czoło")
        tap("Średnia")
        tap("Sztywne mocowanie")
        ui.onNodeWithText("Średnica toczona [mm]").performTextInput("50")
        tap("Dobierz narzędzie")
        tap("Iscar")
        tap("6 – Stal testowa")
        tap("G1")
        // vc = 100 + 0,3 × 100 = 130 m/min; n = 1000 × 130 / (π × 50) = 828
        see("130 m/min (katalog: 100–200 m/min)")
        see("828 obr/min")
        see("strona 9 pliku PDF")
        shot("predkosc")
    }

    @Test fun materialSearchLeadsToWizardWithMatchingSpeeds() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        fun load(data: String, ready: () -> Boolean) {
            ui.runOnUiThread { model.importCatalog { data } }
            ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); ready() }
        }
        load(
            """{"kind":"materials","maker":"Kennametal","source":"t.pdf","rows":[
               {"group":"M2","number":"9.9992","DIN":"X test","page":5}]}""",
        ) { !model.materials.isEmpty }
        load(
            """{"kind":"speeds","sources":{"Kennametal":"t.pdf"},"rows":[
               {"maker":"Kennametal","iso":"M","group":"M1","material":"a","grade":"G1","start":100,"page":9},
               {"maker":"Kennametal","iso":"M","group":"M2","material":"b","grade":"G2","start":120,"page":9}]}""",
        ) { !model.speeds.isEmpty }
        tap("Oznaczenie → grupa")
        ui.onNodeWithTag("material").performTextInput("9.9992")
        see("M2 – nierdzewna austenityczna")
        shot("material")
        tap("Dobierz narzędzie do toczenia")
        tap("Zewnątrz")
        // Pytanie o materiał jest pominięte, a „wstecz” wraca od razu do pierwszego.
        see("Jaki kształt?")
        back()
        see("Gdzie toczysz?")
        tap("Zewnątrz")
        tap("Wałek i czoło")
        tap("Średnia")
        tap("Sztywne mocowanie")
        ui.onNodeWithText("Średnica toczona [mm]").performTextInput("50")
        tap("Dobierz narzędzie")
        see("grupa M2")
        // Dokładny napis: tytuł sekcji łamaczy też zawiera nazwę producenta.
        ui.onNodeWithText("Kennametal").performScrollTo().performClick()
        see("M2 – nierdzewna")
        assertTrue(ui.onAllNodesWithText("M1 – nierdzewna", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun wizardShowsBreakerRangesWithWarning() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        val data = """{"kind":"chipbreakers","maker":"Kennametal","source":"t.pdf","rows":[
            {"style":"MG-TT","operation":"medium machining","family":"Kenloc","materials":["P"],
             "f_min":0.2,"f_max":0.4,"ap_min":1.0,"ap_max":9.0,"page":7}]}"""
        ui.runOnUiThread { model.importCatalog { data } }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.breakers.isEmpty }
        tap("Kreator narzędzia")
        tap("Toczenie i wytaczanie")
        tap("Zewnątrz")
        tap("P – Stal")
        tap("Wałek i czoło")
        tap("Średnia")
        tap("Sztywne mocowanie")
        ui.onNodeWithText("Średnica toczona [mm]").performTextInput("50")
        tap("Dobierz narzędzie")
        tap("MG-TT")
        see("0,2–0,4 mm/obr")
        see("0,3 mm/obr")
        see("nie bierz więcej niż")
        see("strona 7 pliku PDF")
        shot("lamacz")
    }

    @Test fun drillSearchAndHeadMatching() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        val data = """{"kind":"drills","maker":"Iscar","source":"t.pdf","items":[
          {"type":"body","code":"DCN TEST-8","DCN":"8.00","DCX":"8.49","SSC":"8.0","LU":"24","coolant":true,"page":2,"printed":10},
          {"type":"head","code":"ICP TEST 082","DC":"8.20","SSC":"8","page":3,"tool_pages":[10],"grades":["IC9"]}]}"""
        ui.runOnUiThread { model.importCatalog { data } }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.drills.isEmpty }
        tap("Węglikowe, głowice")
        tap("Korpus na wymienną głowicę")
        ui.onNodeWithText("Średnica [mm]").performScrollTo().performTextInput("8,2")
        shot("wiertla")
        tap("DCN TEST-8")
        see("Pasujące głowice (1)")
        tap("ICP TEST 082")
        see("Pasujące korpusy (1)")
        shot("glowica")
        back()
        see("Pasujące głowice (1)")
        back()
        see("Znalezione (1)")
    }

    @Test fun assistantAnswersAndOpensDrill() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        val data = """{"kind":"drills","maker":"Ingersoll","source":"t.pdf","items":[
          {"type":"body","code":"TCAP 99R-T","DC":"99","MIID":"XCMT 9904","page":1,"printed":1},
          {"type":"insert","code":"XCMT 990404 TT","page":2,"tool_pages":[1]}]}"""
        ui.runOnUiThread { model.importCatalog { data } }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.drills.isEmpty }
        tap("Napisz, czego szukasz")
        ui.onNodeWithTag("pytanie").performTextInput("wiertło tcap 99 płytki")
        tap("Zapytaj")
        see("XCMT 990404 TT")
        shot("asystent")
        tap("XCMT 990404 TT  (Ingersoll)")
        see("Pasujące korpusy (1)")
        back()
        see("Wyczyść rozmowę")
    }

    @Test fun hornGrooveSearchAndHolder() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        val data = """{"kind":"horn","maker":"Horn","source":"t.pdf","items":[
          {"type":"insert","code":"R998.0200.T","operations":["rowek wewnętrzny"],"seats":["998001"],"w":"2","tmax":"2","Dmin":"8","page":1},
          {"type":"holder","code":"B998.0012.T","operations":[],"seats":["998001"],"d":"12","page":2}]}"""
        ui.runOnUiThread { model.importCatalog { data } }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.horn.isEmpty }
        tap("Horn Supermini i Mini")
        ui.onNodeWithText("Średnica otworu [mm]").performScrollTo().performTextInput("12")
        ui.onNodeWithText("Szerokość rowka [mm]").performScrollTo().performTextInput("2")
        shot("horn")
        tap("R998.0200.T")
        see("Pasujące oprawki (1)")
        tap("B998.0012.T")
        see("Pasujące płytki (1)")
        back()
        see("Pasujące oprawki (1)")
        back()
        see("Płytki (1)")
    }

    @Test fun assistantRemembersToolAfterConfirmation() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        tap("Napisz, czego szukasz")
        fun ask(text: String) {
            ui.onNodeWithTag("pytanie").performScrollTo().performTextInput(text)
            tap("Zapytaj")
        }
        ask("zapamiętaj: TEST 77 płytka ABCD 123")
        assertTrue(model.notes.none { it.tool == "TEST 77" })
        tap("✔ Zapisz")
        ask("co do test 77?")
        see("Twój zapis: TEST 77 → płytka ABCD 123")
        shot("pamiec")
        tap("Moje narzędzia")
        see("płytka: ABCD 123")
        // Nowy model, jak po ponownym uruchomieniu, widzi zapis.
        val restarted = ui.runOnUiThread { AppViewModel(model.getApplication()) }
        assertEquals("ABCD 123", restarted.notes.first { it.tool == "TEST 77" }.part)
        tap("Usuń")
        tap("Na pewno usunąć?")
        assertTrue(model.notes.none { it.tool == "TEST 77" })
    }

    @Test fun aiTranslatesOnlyWhenKeyIsSet() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        // Magazyn kluczy Androida nie działa w testach, więc sprawdzamy zachowanie bez klucza i z odmową zapisu.
        tap("Napisz, czego szukasz")
        ui.onNodeWithTag("pytanie").performScrollTo().performTextInput("zrób mi kawę")
        tap("Zapytaj")
        see("Nie rozumiem")
        assertTrue(!model.aiBusy)
        assertTrue(ui.onAllNodesWithText("Zapytaj AI", substring = true).fetchSemanticsNodes().isEmpty())
        ui.onNodeWithTag("klucz-ai").performScrollTo().performTextInput("zly klucz")
        tap("Zapisz klucz")
        see("To nie wygląda na klucz API")
        shot("deepseek")
    }

    @Test fun assistantAndScreenShowScrews() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        val data = """{"kind":"parts","maker":"Test","source":"t","items":[
            {"tool":"MCLNR 2525M12","catalog":"t.pdf","page":5,"insert":"CN..120408",
             "parts":[["Podkładka","ICSN433"],["Śruba docisku","STCM20"]]}]}"""
        ui.runOnUiThread { model.importCatalog { data } }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.parts.isEmpty }
        ui.runOnUiThread {
            model.question = "śrubka do MCLNR 2525M12"
            model.ask()
        }
        ui.waitForIdle()
        ui.runOnUiThread { model.follow(model.chat.last().second.links.first()) }
        see("STCM20")
        shot("czesci")
        tap("ICSN433")
        see("Narzędzia z tą częścią (1)")
        shot("czesci-uzycie")
        ui.runOnUiThread { model.clearCatalog() }
    }

    @Test fun parameterScreensWithPrivateData() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        org.junit.Assume.assumeTrue(base != null && File(base, "gwinty.json").isFile)
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        for (name in listOf("gwinty.json", "wiercenie_iscar.json", "iscar_wiertla.json")) {
            ui.runOnUiThread { model.importCatalog { File(base, name).readText() } }
            ui.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        }
        ui.runOnUiThread {
            model.openDrill(model.drills.items.first { model.drilling.adviceFor(it) != null && it.diameter == 8.0 })
        }
        see("Parametry wiercenia wg katalogu")
        ui.onNodeWithText("Posuw na start", substring = true).performScrollTo()
        shot("param-wiertlo")
        back()
        ui.runOnUiThread { model.importCatalog { File(base, "wiercenie_narzedzia.json").readText() } }
        ui.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        ui.runOnUiThread { model.openDrill(model.drills.items.first { it.code.startsWith("DR120-024") }) }
        ui.onNodeWithText("Posuw na start", substring = true).performScrollTo()
        see("Łamacz wióra płytki:")
        shot("param-dr")
        back()
        ui.runOnUiThread { model.openDrill(model.drills.items.first { it.code.startsWith("IDI 12") && it.code.endsWith("-SG") }) }
        ui.onNodeWithText("Posuw na start", substring = true).performScrollTo()
        shot("param-idi")
        back()
        tap("Kreator narzędzia")
        ui.runOnUiThread {
            model.open(pl.narzedziownik.cnc.ui.Screen.THREAD)
            model.thread.spec = pl.narzedziownik.cnc.domain.Threads.coarse.first { it.major == 20.0 }
            model.thread.step = 5
        }
        see("Przejścia wg katalogu: 10")
        ui.onNodeWithText("Przejścia wg katalogu", substring = true).performScrollTo()
        shot("param-gwint")
        ui.runOnUiThread { model.clearCatalog() }
    }

    @Test fun homeLayoutsCanBeSwitched() {
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        shot("uklad-kafle")
        tap("Ustawienia: układ i wygląd")
        shot("uklad-ustawienia")
        tap("Rozwijane grupy")
        back()
        see("Wiercenie")
        ui.onNodeWithText("Wiertła HSS").assertDoesNotExist()
        shot("uklad-grupy-zwiniete")
        tap("Wiercenie")
        see("Wiertła HSS")
        shot("uklad-grupy")
        ui.runOnUiThread { model.switchLayout(HomeLayout.LIST) }
        see("Pudełka i części")
        shot("uklad-lista")
        ui.runOnUiThread { model.switchLayout(HomeLayout.TABS) }
        ui.onNodeWithContentDescription("Zakładka Wiercenie").performClick()
        see("Wiertła HSS")
        shot("uklad-zakladki")
        ui.runOnUiThread { model.switchLayout(HomeLayout.MENU) }
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.waitForIdle()
        shot("uklad-menu")
        ui.onNodeWithText("Kalkulatory").performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(Screen.CALCULATORS, model.screen)
        // Menu działa też z innych ekranów, a „Wstecz” prowadzi potem prosto na główny.
        ui.onNodeWithContentDescription("Menu").performClick()
        ui.waitForIdle()
        ui.onAllNodesWithText("Materiały").onFirst().performScrollTo().performClick()
        ui.waitForIdle()
        assertEquals(Screen.MATERIALS, model.screen)
        back()
        assertEquals(Screen.HOME, model.screen)
        ui.runOnUiThread { model.switchLayout(HomeLayout.TILES) }
    }

    @Test fun groovingScreensWithPrivateData() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        org.junit.Assume.assumeTrue(base != null && File(base, "taegutec_rowki.json").isFile)
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        ui.runOnUiThread { model.importCatalog { File(base, "taegutec_rowki.json").readText() } }
        ui.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        tap("Odcinanie i rowki")
        ui.onNodeWithTag("szukaj-rowki").performTextInput("TDC 2")
        shot("rowki-szukaj")
        ui.runOnUiThread { model.openGroove(model.grooving.inserts.first { it.code == "TDC 2" }) }
        see("Parametry wg katalogu")
        ui.runOnUiThread { model.grooveDiameter = "40" }
        ui.onNodeWithText("Na start", substring = true).performScrollTo()
        shot("rowki-plytka")
        back()
        shot("rowki-lista")
        ui.runOnUiThread { model.clearCatalog() }
    }

    @Test fun materialCardWithPrivateData() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        org.junit.Assume.assumeTrue(base != null && File(base, "karty_materialow.json").isFile)
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        listOf("karty_materialow.json", "predkosci.json", "taegutec_rowki.json").forEach { name ->
            ui.runOnUiThread { model.importCatalog { File(base, name).readText() } }
            ui.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        }
        ui.runOnUiThread {
            model.question = "Dziś obrabiam materiał 35ncd16"
            model.ask()
        }
        ui.waitForIdle()
        shot("karta-asystent")
        ui.runOnUiThread { model.follow(model.chat.last().second.links.first()) }
        see("maks. 269 HB")
        shot("karta-gora")
        ui.onNodeWithText("Ulepszona 340–415 HB").performScrollTo().performClick()
        ui.onNodeWithText("Odcinanie, TT9080").performScrollTo()
        see("50–70 m/min")
        shot("karta-predkosci")
        ui.onNodeWithText("Wskazówki i źródła").performScrollTo()
        shot("karta-zrodla")
        ui.runOnUiThread { model.materialQuery = "C51000" }
        ui.onNodeWithText("Wskazówki i źródła").performScrollTo()
        shot("karta-braz")
        ui.runOnUiThread { model.clearCatalog() }
    }

    @Test fun hssScreenWithPrivateData() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        org.junit.Assume.assumeTrue(base != null && File(base, "hss_hartner.json").isFile)
        val model = ui.runOnUiThread { ViewModelProvider(ui.activity)[AppViewModel::class.java] }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.catalogLoading }
        ui.runOnUiThread { model.importCatalog { File(base, "hss_hartner.json").readText() } }
        ui.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); !model.hss.isEmpty }
        ui.runOnUiThread {
            model.question = "wiertło hss fi 10 mosiądz"
            model.ask()
        }
        ui.waitForIdle()
        ui.runOnUiThread { model.follow(model.chat.last().second.links.first()) }
        ui.onNodeWithText("Posuw minutowy", substring = true).performScrollTo()
        see("1273 obr/min")
        shot("hss")
        ui.runOnUiThread { model.clearCatalog() }
    }

    @Test fun scannedCodeCanBeRememberedAndDecoded() {
        tap("Kody i napisy")
        see("Włącz aparat")
        ui.runOnUiThread {
            val model = ViewModelProvider(ui.activity)[AppViewModel::class.java]
            model.scan.add(
                listOf(ScannedCode("7312345678906", "07312345678906")),
                listOf("CNMG 120408-PM"), trusted = true,
            )
        }
        see("Nowy kod")
        ui.onNodeWithTag("kod-cecha").performScrollTo().performTextInput("CNMG 120408-PM")
        tap("Sandvik")
        tap("Zapamiętaj kod")
        see("Znany kod")
        shot("skaner")
        back()
        tap("Zapamiętane pudełka")
        see("CNMG 120408-PM")
        ui.onAllNodesWithText("Dekoduj").onFirst().performScrollTo().performClick()
        see("Co oznacza")
    }

    @Test fun liveLabelNeedsTwoReadings() {
        val scan = ScanState()
        scan.add(emptyList(), listOf("CNMG 120408"), trusted = false)
        assertTrue(scan.designations.isEmpty())
        scan.add(emptyList(), listOf("CNMG 120408"), trusted = false)
        assertEquals(listOf("CNMG 120408"), scan.designations.toList())
    }

    @Test fun turningWizardGivesInsertAndHolder() {
        tap("Kreator narzędzia")
        tap("Toczenie i wytaczanie")
        tap("Zewnątrz")
        tap("P – Stal")
        tap("Wałek i czoło")
        tap("Zgrubna")
        tap("Sztywne mocowanie")
        ui.onNodeWithText("Średnica toczona [mm]").performTextInput("80")
        tap("Dobierz narzędzie")
        see("CNMG 120412")
        see("PCLNR 2525M12")
        shot("toczenie")
        // Przycisk jest przy płytce głównej i zamiennej.
        ui.onAllNodesWithText("Szczegóły i oprawki").onFirst().performScrollTo().performClick()
        see("Co oznacza")
    }

    @Test fun threadWizardAsksForDiameterWhenOnlyTpiIsKnown() {
        tap("Kreator narzędzia")
        tap("M, MF, UNC")
        tap("UNF calowy")
        ui.onNodeWithText("Zwoje na cal", substring = true).performTextInput("20")
        see("7/16-20 UNF")
        tap("1/2-20 UNF")
        tap("Zewnętrzny")
        tap("Prawy")
        tap("P – Stal")
        see("16ER 20 UN")
        shot("gwint")
    }

    @Test fun decoderChecksCompatibilityAndBackReturnsHome() {
        tap("Dekoder cech")
        ui.onNodeWithTag("cecha").performTextInput("PCLNR2525M12")
        see("Pasujące płytki")
        ui.onNodeWithTag("dopasowanie").performScrollTo().performTextInput("CCMT120408")
        see("Nie pasuje")
        back()
        see("Kształty płytek")
    }
}
