package com.mustafadroid.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.mustafadroid.app.core.Access
import com.mustafadroid.app.core.Catalog
import com.mustafadroid.app.core.Kind
import com.mustafadroid.app.ui.Glyph.*

/** Daire (durak halkası). Dolgu olarak kullanılırsa dolu nokta olur. */
private fun ring(x: Number, y: Number, r: Number): String {
    val d = r.toFloat() * 2
    return "M${x.toFloat() - r.toFloat()} ${y}a$r $r 0 1 1 $d 0a$r $r 0 1 1 ${-d} 0Z"
}

/** Köşeleri yuvarlatılmış dikdörtgen. */
private fun box(x: Number, y: Number, w: Number, h: Number, r: Number = 2): String {
    val dx = w.toFloat() - r.toFloat() * 2
    val dy = h.toFloat() - r.toFloat() * 2
    return "M${x.toFloat() + r.toFloat()} ${y}h${dx}a$r $r 0 0 1 $r ${r}v${dy}a$r $r 0 0 1 -$r ${r}h${-dx}a$r $r 0 0 1 -$r -${r}v${-dy}a$r $r 0 0 1 $r -${r}Z"
}

private const val BUBBLE = "M6 4H18a2 2 0 0 1 2 2V14a2 2 0 0 1 -2 2H12L8 20V16H6a2 2 0 0 1 -2 -2V6a2 2 0 0 1 2 -2Z"
private const val HANDSET = "M5 4H8.5L10 8.5L7.5 10.5a12 12 0 0 0 6 6L15.5 14L20 15.5V19a1.5 1.5 0 0 1 -1.5 1.5C10.5 20.5 3.5 13.5 3.5 5.5A1.5 1.5 0 0 1 5 4Z"
private const val SPEAKER_CONE = "M4 9.5V14.5H7.5L12 18.5V5.5L7.5 9.5Z"
private const val SHIELD_BODY = "M12 3L19 5.5V11.5C19 16 16 19 12 21C8 19 5 16 5 11.5V5.5Z"
private const val CORNERS = "M4 8V6a2 2 0 0 1 2 -2H8M16 4H18a2 2 0 0 1 2 2V8M20 16V18a2 2 0 0 1 -2 2H16M8 20H6a2 2 0 0 1 -2 -2V16"
private const val CLOUD_BODY = "M7.5 19a4 4 0 0 1 -0.5 -8a5.5 5.5 0 0 1 10.5 -0.5a4.3 4.3 0 0 1 -0.5 8.5Z"

/**
 * Uygulamanın kendi ikonları: metro haritası dili. 24x24 ızgara, çizim 3..21 arasında, çizgi 2, uçlar yuvarlak.
 * [stroke] çizgi, [fill] dolu nokta; ikisi de SVG path metni.
 */
enum class Glyph(internal val stroke: String, internal val fill: String = "") {
    // Arayüz
    BACK("M19.5 12H4.5M11 5.5L4.5 12L11 18.5"),
    CLOSE("M6 6L18 18M18 6L6 18"),
    PLUS("M12 5V19M5 12H19"),
    SEARCH(ring(10.5, 10.5, 6.5) + "M15.5 15.5L20 20"),
    MORE("", ring(12, 5, 1.75) + ring(12, 12, 1.75) + ring(12, 19, 1.75)),
    PLAY("M8 5V19L19 12Z"),
    CHECK("M4.5 12.5L10 18L19.5 7"),
    TRASH("M4 7H20M9 7V4H15V7M6 7L7 19a2 2 0 0 0 2 2H15a2 2 0 0 0 2 -2L18 7M12 11.5V16.5"),
    COPY(box(9, 9, 11, 11) + "M15 5.5a2 2 0 0 0 -2 -1.5H6a2 2 0 0 0 -2 2V13a2 2 0 0 0 1.5 2"),
    PENCIL("M4 20L5 15L15.5 4.5L19.5 8.5L9 19ZM12.5 7.5L16.5 11.5"),
    SETTINGS("M4 8H11M17 8H20M4 16H7M13 16H20" + ring(14, 8, 3) + ring(10, 16, 3)),
    MACROS(ring(5.5, 5.5, 2.5) + ring(18.5, 12, 2.5) + ring(5.5, 18.5, 2.5) + "M8 5.5H14.5a4 4 0 0 1 4 4M18.5 14.5a4 4 0 0 1 -4 4H8"),
    VARIABLE("M9 4a3 3 0 0 0 -3 3V9.5a2.5 2.5 0 0 1 -2.5 2.5a2.5 2.5 0 0 1 2.5 2.5V17a3 3 0 0 0 3 3M15 4a3 3 0 0 1 3 3V9.5a2.5 2.5 0 0 0 2.5 2.5a2.5 2.5 0 0 0 -2.5 2.5V17a3 3 0 0 1 -3 3", ring(12, 12, 2)),
    LOG(ring(6.5, 6.5, 2.5) + ring(6.5, 17.5, 2.5) + "M6.5 9V15M13 6.5H20M13 12H17M13 17.5H20"),
    SHIELD(SHIELD_BODY + "M8.5 12L11 14.5L15.5 9.5"),
    TEMPLATES(box(4, 10, 16, 10) + "M6 6.5H18M8.5 3H15.5"),
    CHEVRON_RIGHT("M9 5L16 12L9 19"),
    CHEVRON_DOWN("M5 9L12 16L19 9"),
    UP("M12 19.5V4.5M5.5 11L12 4.5L18.5 11"),
    DOWN("M12 4.5V19.5M5.5 13L12 19.5L18.5 13"),
    BACKUP("M12 3.5V14.5M7.5 10L12 14.5L16.5 10M4 15.5V18a2 2 0 0 0 2 2H18a2 2 0 0 0 2 -2V15.5"),
    RESTORE("M4.5 9a8 8 0 1 1 -0.5 4M4 4V9H9", ring(12, 12, 2)),
    WARNING("M10.3 5L3.5 17a2 2 0 0 0 1.7 3H18.8a2 2 0 0 0 1.7 -3L13.7 5a2 2 0 0 0 -3.4 0ZM12 9.5V13", ring(12, 16.5, 1.25)),
    INFO(ring(12, 12, 8.5) + "M12 11.5V16", ring(12, 8, 1.25)),
    QUESTION(ring(12, 12, 8.5) + "M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3a1.6 1.6 0 0 0 -1 1.5", ring(12, 16.5, 1.25)),
    KEY(ring(8, 16, 4) + "M11 13L20 4M16 8L19 11"),
    PIN("M8.5 3.5H15.5M10 3.5V9.5L7 14H17L14 9.5V3.5M12 14V20.5"),
    POWER("M12 3.5V11.5M7 6.5a8 8 0 1 0 10 0"),
    FLAG(ring(7, 18.5, 2.5) + "M7 16V3.5H19L16 7.75L19 12H7"),
    FOLD("M7.5 3.5L12 8L16.5 3.5M7.5 20.5L12 16L16.5 20.5M4 12H20"),
    UNFOLD("M7.5 7.5L12 3L16.5 7.5M7.5 16.5L12 21L16.5 16.5M4 12H20"),

    // Zaman
    CLOCK(ring(12, 12, 8.5) + "M12 7V12L15.5 14"),
    CALENDAR(box(4, 5, 16, 15) + "M4 10H20M8 3V6M16 3V6", ring(15.5, 15, 1.75)),
    ALARM(ring(12, 13, 7) + "M12 9V13L14.5 14.5M3.5 7L7 4M20.5 7L17 4"),
    TIMER(ring(12, 13.5, 7) + "M12 9.5V13.5M9.5 3H14.5M18.5 5.5L20 7"),
    HOURGLASS("M6 3.5H18M6 20.5H18M7.5 3.5V7L12 12L7.5 17V20.5M16.5 3.5V7L12 12L16.5 17V20.5"),
    SUN(ring(12, 12, 4) + "M12 3V4M12 20V21M3 12H4M20 12H21M5.6 5.6L6.3 6.3M17.7 17.7L18.4 18.4M18.4 5.6L17.7 6.3M6.3 17.7L5.6 18.4"),
    SUNRISE("M3 19H21M7 19V18a5 5 0 0 1 10 0V19M12 6V8.5M4 10.5L5.5 12M20 10.5L18.5 12"),
    MOON("M20 14a8.5 8.5 0 1 1 -10 -10a7.5 7.5 0 0 0 10 10Z"),
    SLEEP("M4 9H12L4 20H12M15 4H20L15 11H20"),

    // Pil ve bağlantı
    BATTERY(box(3, 7, 15, 10) + "M21 10.5V13.5M7 10.5V13.5M11 10.5V13.5"),
    BATTERY_SAVER(box(3, 7, 15, 10) + "M21 10.5V13.5M8 12H13M10.5 9.5V14.5"),
    CHARGE("M13.5 3L5.5 13.5H12L10.5 21L18.5 10.5H12Z"),
    THERMOMETER("M7 13.7V6a3 3 0 0 1 6 0V13.7a4.25 4.25 0 1 1 -6 0ZM17 5H19.5M17 9.5H19.5", ring(10, 16.75, 2)),
    WIFI("M3.5 10a12 12 0 0 1 17 0M7 14a7 7 0 0 1 10 0", ring(12, 18, 1.75)),
    INTERNET(ring(12, 12, 8.5) + "M3.5 12H20.5M12 3.5C7.5 8 7.5 16 12 20.5C16.5 16 16.5 8 12 3.5"),
    BLUETOOTH("M6.5 7.5L17 16L12 20.5V3.5L17 8L6.5 16.5"),
    AIRPLANE("M10 9V5a2 2 0 0 1 4 0V9L21 13.5V16L14 14V17.5L16.5 19.5V21L12 20L7.5 21V19.5L10 17.5V14L3 16V13.5Z"),
    LOCATION("M12 21C8 16.5 5.5 13.5 5.5 9.5a6.5 6.5 0 0 1 13 0C18.5 13.5 16 16.5 12 21Z", ring(12, 9.5, 2)),
    GPS(ring(12, 12, 6) + "M12 3V6M12 18V21M3 12H6M18 12H21", ring(12, 12, 2)),
    HEADSET("M4 15V12a8 8 0 0 1 16 0V15" + box(4, 14, 4, 6, 1.5) + box(16, 14, 4, 6, 1.5)),
    NFC("M5.5 9a6 6 0 0 1 0 6M10 6.5a11 11 0 0 1 0 11M14.5 4a16 16 0 0 1 0 16"),
    USB("M12 19V4M9 6.5L12 3.5L15 6.5M12 16.5L6 13.5V10M12 13.5L18 10.5V8", ring(12, 19, 2) + ring(6, 9.5, 2) + ring(18, 7.5, 2)),
    SIGNAL("M4.5 20V17M9.5 20V13M14.5 20V8.5M19.5 20V4"),
    TOWER("M8.5 20.5L12 10L15.5 20.5M7.5 13.5a5.5 5.5 0 0 1 0 -7M16.5 6.5a5.5 5.5 0 0 1 0 7M5 16a10 10 0 0 1 0 -12M19 4a10 10 0 0 1 0 12", ring(12, 10, 2)),
    HOTSPOT("M8 16a5.7 5.7 0 0 1 0 -8M16 8a5.7 5.7 0 0 1 0 8M5.7 18.4a9 9 0 0 1 0 -12.8M18.3 5.6a9 9 0 0 1 0 12.8", ring(12, 12, 2)),
    DATA("M8 19.5V4.5M4 8.5L8 4.5L12 8.5M16 4.5V19.5M12 15.5L16 19.5L20 15.5"),
    SIM("M10 3H17a2 2 0 0 1 2 2V19a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2V8Z" + box(9, 11, 6, 6, 1)),
    VPN(SHIELD_BODY + "M12 11V15", ring(12, 10, 2)),
    NETWORK(box(9, 3, 6, 5, 1) + box(3, 16, 6, 5, 1) + box(15, 16, 6, 5, 1) + "M12 8V12M6 16V14a2 2 0 0 1 2 -2H16a2 2 0 0 1 2 2V16"),
    WEB(box(3, 4, 18, 16) + "M3 9H21M7 13H14M7 16.5H11"),
    LINK("M10 8H7.5a4 4 0 0 0 0 8H10M14 8H16.5a4 4 0 0 1 0 8H14M9 12H15"),
    CLOUD(CLOUD_BODY),
    UPLOAD("M7 17.5a4 4 0 0 1 0 -8a5.5 5.5 0 0 1 10.5 -0.5a4.5 4.5 0 0 1 0 8.5M12 20.5V12.5M9 15L12 12L15 15"),

    // Cihaz ve ses
    SCREEN(box(6, 3, 12, 18, 2.5) + "M11 17.5H13"),
    ROTATE("M9 4L20 15L15 20L4 9ZM15 3.5a8 8 0 0 1 5.5 5.5M9 20.5a8 8 0 0 1 -5.5 -5.5"),
    FLIP("M7 8.5V5a2 2 0 0 1 2 -2H15a2 2 0 0 1 2 2V8.5M7 15.5V19a2 2 0 0 0 2 2H15a2 2 0 0 0 2 -2V15.5M3.5 12H20.5"),
    PROXIMITY(box(4, 4, 8, 16) + "M15.5 9a5 5 0 0 1 0 6M18.5 6.5a9 9 0 0 1 0 11"),
    SHAKE("M10.5 4L18 7L13.5 20L6 17ZM3.5 6V11M20.5 13V18"),
    VIBRATE(box(8, 4, 8, 16) + "M4 9V15M20 9V15"),
    BRIGHTNESS(ring(12, 12, 4.5), "M12 7.5a4.5 4.5 0 0 1 0 9Z" + ring(12, 4, 1.25) + ring(12, 20, 1.25) + ring(4, 12, 1.25) + ring(20, 12, 1.25) + ring(6.3, 6.3, 1.25) + ring(17.7, 17.7, 1.25) + ring(17.7, 6.3, 1.25) + ring(6.3, 17.7, 1.25)),
    FLASHLIGHT("M6.5 3.5H17.5V7L15.5 10.5V20.5H8.5V10.5L6.5 7ZM6.5 7H17.5", ring(12, 14, 1.25)),
    BULB("M9 15.5a6.5 6.5 0 1 1 6 0V17.5H9ZM10 21H14"),
    KEYBOARD(box(3, 6, 18, 12) + "M9 14.5H15", ring(7, 10, 1.25) + ring(10.35, 10, 1.25) + ring(13.65, 10, 1.25) + ring(17, 10, 1.25)),
    SYNC("M4.5 10a7.8 7.8 0 0 1 14 -2.2M19 3.5V8H14.5M19.5 14a7.8 7.8 0 0 1 -14 2.2M5 20.5V16H9.5"),
    FULLSCREEN("M4 9V4H9M15 4H20V9M20 15V20H15M9 20H4V15"),
    ACCESSIBILITY("M5 8.5L12 10L19 8.5M12 10V14M8.5 20.5L12 14L15.5 20.5", ring(12, 5, 2)),
    BELL("M6 10a6 6 0 0 1 12 0V14L20 17H4L6 14ZM10 20.5H14"),
    BELL_OFF("M9 4.8a6 6 0 0 1 9 5.2V13M6 9.5V14L4 17H16.5M10 20.5H14M4 4L20 20"),
    RINGER("M7.5 10.5a4.5 4.5 0 0 1 9 0V14L18 17H6L7.5 14ZM10.5 20.5H13.5M3.5 10a8 8 0 0 1 2.5 -5.5M20.5 10a8 8 0 0 0 -2.5 -5.5"),
    DND(ring(12, 12, 8.5) + "M8 12H16"),
    MUSIC(ring(6.5, 17.5, 2.5) + ring(16.5, 15.5, 2.5) + "M9 17.5V6L19 4V15.5"),
    VOLUME(SPEAKER_CONE + "M15.5 9a4.5 4.5 0 0 1 0 6M18 6a8.5 8.5 0 0 1 0 12"),
    SPEAKER(box(6, 3, 12, 18) + ring(12, 14.5, 3), ring(12, 7.5, 1.5)),
    MIC(box(9, 3, 6, 11, 3) + "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21"),
    MIC_OFF("M9 9.5V11a3 3 0 0 0 4 2.8M15 9.5V6a3 3 0 0 0 -5.6 -1.5M5.5 11a6.5 6.5 0 0 0 10 5.5M18.5 11a6.5 6.5 0 0 1 -0.5 2.5M12 17.5V21M4 4L20 20"),
    SPEAK(BUBBLE + "M8.5 9V11M12 7.5V12.5M15.5 9V11"),

    // Uygulama, iletişim
    APP(box(4, 4, 6, 6, 1.5) + box(14, 4, 6, 6, 1.5) + box(4, 14, 6, 6, 1.5) + ring(17, 17, 3)),
    PACKAGE("M12 3L20 7.5V16.5L12 21L4 16.5V7.5ZM4 7.5L12 12L20 7.5M12 12V21"),
    SMS(BUBBLE, ring(8.25, 10, 1.25) + ring(12, 10, 1.25) + ring(15.75, 10, 1.25)),
    MESSAGE(BUBBLE + "M8 8.5H16M8 12H13"),
    CALL(HANDSET),
    CALL_END(HANDSET + "M15 4L20 9M20 4L15 9"),
    CONTACT(ring(12, 8, 4) + "M4.5 20a7.5 7.5 0 0 1 15 0"),
    EMAIL(box(3, 5, 18, 14) + "M3.5 7L12 13.5L20.5 7"),
    SHARE("M12 14.5V3.5M8 7L12 3.5L16 7M7.5 11H7a2 2 0 0 0 -2 2V18.5a2 2 0 0 0 2 2H17a2 2 0 0 0 2 -2V13a2 2 0 0 0 -2 -2H16.5"),
    SEND("M20.5 3.5L3.5 10L10.5 13.5L14 20.5ZM10.5 13.5L20.5 3.5"),
    REPLY("M9 4.5L4 9.5L9 14.5M4 9.5H15a5 5 0 0 1 0 10H11"),
    HOME("M3.5 11.5L12 4L20.5 11.5M6 9.5V18a2 2 0 0 0 2 2H16a2 2 0 0 0 2 -2V9.5M12 20V15"),
    WORK(box(3, 8, 18, 12) + "M9 8V6a2 2 0 0 1 2 -2H13a2 2 0 0 1 2 2V8M3 13.5H21"),
    CLIPBOARD("M9 5H7a2 2 0 0 0 -2 2V19a2 2 0 0 0 2 2H17a2 2 0 0 0 2 -2V7a2 2 0 0 0 -2 -2H15M9 12H15M9 16H12.5" + box(9, 3, 6, 4, 1)),

    // Ekran
    TAP("M9 14V5a1.75 1.75 0 0 1 3.5 0V10.5L17.5 11.7a2.5 2.5 0 0 1 2 2.8L19 18a3.5 3.5 0 0 1 -3.5 3H12.5a4 4 0 0 1 -3.2 -1.6L5 14.5a1.6 1.6 0 0 1 2.5 -2Z"),
    SWIPE(ring(6, 12, 2.5) + "M8.5 12H20.5M16 7.5L20.5 12L16 16.5"),
    POINT(CORNERS, ring(12, 12, 2.5)),
    SCAN(CORNERS + "M8 10H16M8 14H13"),
    TILE(box(3.5, 4, 17, 7, 3.5) + ring(7, 17, 3) + ring(17, 17, 3), ring(8, 7.5, 1.5)),
    WIDGET(box(4, 3, 16, 18, 2.5), box(7.5, 6.5, 9, 6, 1) + ring(9, 16.75, 1.5) + ring(15, 16.75, 1.5)),
    FLOATING(ring(12, 12, 8.5), ring(12, 12, 4)),
    DIALOG(box(3, 5, 18, 14) + "M7 9.5H17M14 14.5H17"),
    SCENE(box(6, 3, 12, 18, 2.5) + "M10 8H14M10 12H14", ring(12, 16.5, 1.5)),
    DRAWER(box(3, 4, 18, 16) + "M13.5 4V20M17 9V15"),
    LAYERS("M12 3.5L20.5 8.5L12 13.5L3.5 8.5ZM3.5 14.5L12 19.5L20.5 14.5"),
    COLOR("M12 3C9 7 6 10.5 6 14.5a6 6 0 0 0 12 0C18 10.5 15 7 12 3ZM12 17a2.5 2.5 0 0 1 -2.5 -2.5"),
    EYE("M3 12C7 5.5 17 5.5 21 12C17 18.5 7 18.5 3 12Z", ring(12, 12, 2.5)),
    BUTTON(box(3, 6, 18, 12, 3) + "M8.5 12H15.5"),
    INPUT(box(3, 6, 18, 12) + "M7.5 10V14"),
    SWITCH(box(3, 7, 18, 10, 5), ring(16, 12, 2.75)),
    SLIDER(ring(9, 12, 3) + "M3 12H6M12 12H21"),
    PROGRESS(box(3, 9, 18, 6, 3), box(3, 9, 10, 6, 3)),

    // Akış ve makro
    MODE("M6.5 18.5a8.5 8.5 0 1 1 11 0M12 12L16 8", ring(12, 12, 2)),
    BRANCH(ring(18, 6, 2.5) + ring(18, 18, 2.5) + "M3.5 12H8L12 6H15.5M8 12L12 18H15.5"),
    MERGE(ring(6, 6, 2.5) + ring(6, 18, 2.5) + "M20.5 12H16L12 6H8.5M16 12L12 18H8.5"),
    LOOP("M14.5 3.5L18 7L14.5 10.5M18 7H8a5 5 0 0 0 -5 5M9.5 20.5L6 17L9.5 13.5M6 17H16a5 5 0 0 0 5 -5"),
    STOP(box(5.5, 5.5, 13, 13)),
    BLOCK(ring(12, 12, 8.5) + "M6 6L18 18"),
    EXIT("M13 4H6a2 2 0 0 0 -2 2V18a2 2 0 0 0 2 2H13M10 12H20.5M16.5 8L20.5 12L16.5 16"),
    SKIP("M5 5.5V18.5L15 12ZM19 5.5V18.5"),
    JUMP("M5.5 17V12a5 5 0 0 1 5 -5H20M16 3L20 7L16 11", ring(5.5, 18.5, 2.25)),
    LABEL("M4 6a2 2 0 0 1 2 -2H11.5L20 12.5a1.5 1.5 0 0 1 0 2L14.5 20a1.5 1.5 0 0 1 -2 0L4 11.5Z", ring(8.5, 8.5, 1.5)),
    GROUP("M8 4H6a2 2 0 0 0 -2 2V18a2 2 0 0 0 2 2H8M16 4H18a2 2 0 0 1 2 2V18a2 2 0 0 1 -2 2H16", ring(12, 8.5, 2) + ring(12, 15.5, 2)),
    NOTE("M20 14V6a2 2 0 0 0 -2 -2H6a2 2 0 0 0 -2 2V18a2 2 0 0 0 2 2H14ZM14 20V14H20M8 9H15"),
    LOCK(box(5, 10, 14, 11) + "M8 10V7a4 4 0 0 1 8 0V10", ring(12, 15.5, 1.75)),
    UNLOCK(box(5, 10, 14, 11) + "M8 10V7a4 4 0 0 1 7.5 -1.9", ring(12, 15.5, 1.75)),

    // Değer, dosya, medya
    CALC(box(5, 3, 14, 18) + "M9 7.5H15", ring(9, 12.5, 1.25) + ring(15, 12.5, 1.25) + ring(9, 16.75, 1.25) + ring(15, 16.75, 1.25)),
    COMPARE("M5 9H19M5 15H19M15.5 4.5L8.5 19.5"),
    DICE(box(4, 4, 16, 16, 3), ring(8.25, 8.25, 1.5) + ring(12, 12, 1.5) + ring(15.75, 15.75, 1.5)),
    TEXT("M5 7.5V5H19V7.5M12 5V19M9 19H15"),
    CODE("M8 7L3 12L8 17M16 7L21 12L16 17M13.5 5L10.5 19"),
    LIST("M9 6H20M9 12H20M9 18H20", ring(4.75, 6, 1.5) + ring(4.75, 12, 1.5) + ring(4.75, 18, 1.5)),
    DICT("M4 6H7M12 6H20M4 12H7M12 12H20M4 18H7M12 18H20"),
    FILE("M7 3H13L19 9V19a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2ZM13 3V9H19"),
    FOLDER("M3 7a2 2 0 0 1 2 -2H9L11.5 8H19a2 2 0 0 1 2 2V17a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2Z"),
    CAMERA("M5 7H8L9.5 4.5H14.5L16 7H19a2 2 0 0 1 2 2V17.5a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V9a2 2 0 0 1 2 -2Z" + ring(12, 13, 3)),
    VIDEO(box(3, 6.5, 12, 11) + "M15 11L21 7.5V16.5L15 13"),
    IMAGE(box(4, 4, 16, 16) + "M4 16.5L9 11.5L13.5 16L16 13.5L20 17.5", ring(15, 8.5, 1.5)),
    QR(box(3.5, 3.5, 6.5, 6.5, 1) + box(14, 3.5, 6.5, 6.5, 1) + box(3.5, 14, 6.5, 6.5, 1), ring(14.5, 14.5, 1.25) + ring(19.5, 14.5, 1.25) + ring(17, 17, 1.25) + ring(14.5, 19.5, 1.25) + ring(19.5, 19.5, 1.25)),
    CHART("M4 4V18a2 2 0 0 0 2 2H20M8 15L12 10L15 13L20 6"),

    // Çevre ve ek cihazlar
    WEATHER("M6.5 20.5a3.25 3.25 0 0 1 -0.3 -6.5a4.5 4.5 0 0 1 8.6 -0.5a3.6 3.6 0 0 1 0.2 7ZM12.3 6.6a3.75 3.75 0 0 1 6 4.4", ring(15.5, 2.9, 1) + ring(20.9, 8.3, 1) + ring(19.5, 4.4, 1) + ring(11.3, 4.4, 1)),
    SENSOR("M3 12H7L10 5L14 19L17 12H21"),
    WALK("M12.5 9L10 14.5L13.5 17L14 21M10 14.5L7 20.5M12.5 9L8 10.5V13.5M12.5 9L15 12H18", ring(13.5, 4.75, 2)),
    WATCH(ring(12, 12, 5.5) + "M9 7L9.5 3H14.5L15 7M9 17L9.5 21H14.5L15 17M12 10V12.5H14"),
    CAR("M4 17V12L6 7a2 2 0 0 1 1.9 -1.3H16.1A2 2 0 0 1 18 7L20 12V17ZM4 12H20M6.5 17V19.5M17.5 17V19.5", ring(7.75, 14.5, 1.1) + ring(16.25, 14.5, 1.1)),
    AI("M10.5 5C11.3 10 13 11.7 18 12.5C13 13.3 11.3 15 10.5 20C9.7 15 8 13.3 3 12.5C8 11.7 9.7 10 10.5 5Z", ring(18.5, 5.5, 1.75)),
    PLUGIN("M9 3V8M15 3V8M6 8H18V11a6 6 0 0 1 -12 0ZM12 17V21"),
    COMPUTER(box(3, 4, 18, 12) + "M12 16V20M8 20H16"),
    DOCK(box(8, 3, 8, 12) + "M4 15V18a2 2 0 0 0 2 2H18a2 2 0 0 0 2 -2V15"),
    TERMINAL(box(3, 4, 18, 16) + "M7 9L10 12L7 15M13 15H17"),
    FINGERPRINT("M5 15V11a7 7 0 0 1 14 0V15M8.5 19V11a3.5 3.5 0 0 1 7 0V14a10 10 0 0 1 -1.5 5.5M12 11V15");

    /** Tek renk; Icon(tint) ile boyanır. */
    val vector: ImageVector by lazy {
        val ink = SolidColor(Color.Black)
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            if (stroke.isNotEmpty()) addPath(addPathNodes(stroke), stroke = ink, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = ink)
        }.build()
    }
}

/** Parçanın ikonu; özel ikonu yoksa grubununki. */
fun glyph(kind: Kind, type: String): Glyph = if (kind == Kind.ELEMENT) elementGlyph(type) else when (type) {
    // Zaman
    "time", "time_range" -> CLOCK
    "interval" -> LOOP
    "sun" -> if (kind == Kind.CONSTRAINT) SUN else SUNRISE
    "monthly", "date", "days", "day_of_month", "month", "calendar", "calendar_add", "calendar_get" -> CALENDAR
    "alarm", "notification_snooze" -> ALARM
    "stopwatch", "timer", "uptime", "screen_timeout" -> TIMER
    "wait", "cooldown", "wait_event", "wait_text" -> HOURGLASS

    // Pil ve bağlantı
    "battery", "battery_level" -> BATTERY
    "battery_saver" -> BATTERY_SAVER
    "battery_temp" -> THERMOMETER
    "power", "charging" -> CHARGE
    "wifi", "wifi_scan" -> WIFI
    "internet", "open_url", "language" -> INTERNET
    "bluetooth", "bluetooth_set", "bluetooth_device" -> BLUETOOTH
    "airplane" -> AIRPLANE
    "location", "get_location", "share_location" -> LOCATION
    "gps", "location_mode", "location_rate" -> GPS
    "headset", "headphones", "media_button" -> HEADSET
    "hotspot", "tethering", "beacon" -> HOTSPOT
    "vpn" -> VPN
    "nfc", "nfc_tag" -> NFC
    "usb", "usb_tether" -> USB
    "mobile", "data", "data_used", "data_used_get" -> DATA
    "signal", "network_type" -> SIGNAL
    "cell", "roaming", "roaming_allowed" -> TOWER
    "sim" -> SIM
    "ip", "udp", "reachable" -> NETWORK
    "http", "http_request" -> WEB
    "link_opened" -> LINK
    "webhook" -> CLOUD
    "http_upload" -> UPLOAD

    // Cihaz
    "boot", "reboot", "power_toggle", "power_menu" -> POWER
    "screen", "screen_on", "screen_state", "system_app" -> SCREEN
    "dark", "dim", "dream", "daydream_start", "ambient" -> MOON
    "sleep" -> SLEEP
    "orientation", "auto_rotate", "rotate_force" -> ROTATE
    "brightness", "auto_brightness" -> BRIGHTNESS
    "light", "led", "edge_light", "camera_ring", "light_off" -> BULB
    "torch", "flashlight" -> FLASHLIGHT
    "keep_awake", "demo_mode" -> EYE
    "immersive", "density" -> FULLSCREEN
    "sync", "sync_account" -> SYNC
    "a11y_service", "a11y_set" -> ACCESSIBILITY
    "keyboard", "keyboard_set", "type_text", "input_key" -> KEYBOARD
    "system_setting", "settings_screen", "setting_write", "app_setting" -> SETTINGS
    "quick_switch", "secure_switch", "macro_state", "trigger_state", "category_state", "app_state", "macro_enabled", "category_enabled", "trigger_enabled", "app_enabled" -> SWITCH
    "locked" -> LOCK
    "shake" -> SHAKE
    "flip" -> FLIP
    "proximity" -> PROXIMITY
    "activity" -> WALK
    "sensor", "sensor_read" -> SENSOR
    "weather", "weather_get" -> WEATHER

    // Ses
    "volume", "volume_step", "volume_key", "volume_long", "volume_show", "sound_level" -> VOLUME
    "ringer", "ringing" -> RINGER
    "dnd" -> DND
    "music", "media", "track", "sound", "ringtone_set", "spotify" -> MUSIC
    "vibrate", "vibrate_ring" -> VIBRATE
    "speak", "speaking" -> SPEAK
    "speakerphone" -> SPEAKER
    "mic", "audio_record", "voice_input", "voice_search", "voice_command", "ai_audio" -> MIC
    "mic_mute" -> MIC_OFF

    // Bildirim ve iletişim
    "notification", "notify", "notifications_get", "notifications_restore", "notification_present", "notification_button", "app_notifications", "service_text" -> BELL
    "notification_removed", "dismiss", "clear_notifications" -> BELL_OFF
    "sms", "sms_sent", "sms_data", "send_sms", "sms_forward", "sms_data_send", "whatsapp", "contact_app", "bubble" -> SMS
    "call", "dial", "call_answer", "in_call" -> CALL
    "call_end" -> CALL_END
    "call_log_open" -> LOG
    "contacts_get" -> CONTACT
    "email" -> EMAIL
    "share", "share_text", "share_file" -> SHARE
    "intent", "send_intent" -> SEND
    "reply", "http_reply", "webhook_reply", "mcp_reply", "return" -> REPLY
    "clipboard", "clipboard_read" -> CLIPBOARD

    // Uygulama
    "app_opened", "launch_app", "foreground_app", "apps_get", "activity_opened", "launch_activity", "shortcut", "icon_shortcut", "app_icon", "service_icon" -> APP
    "app_closed", "close_app", "break" -> EXIT
    "package", "app_installed" -> PACKAGE
    "force_stop", "app_disable", "block_touch" -> BLOCK
    "home", "launcher", "nav" -> HOME
    "recents", "overlay_hide", "overlay_remove", "overlay_click", "overlay_bar" -> LAYERS
    "work_profile" -> WORK
    "app_started", "open_app", "macro_run", "macro_running", "by_trigger", "invoked", "routine" -> MACROS

    // Ekran
    "manual", "ui_click", "click_text", "tap", "launch_press" -> TAP
    "swipe" -> SWIPE
    "pick_point" -> POINT
    "screen_text", "read_screen", "view_text", "ui_layout" -> SCAN
    "tile", "tile_set" -> TILE
    "widget", "widget_set" -> WIDGET
    "floating", "floating_config" -> FLOATING
    "toast" -> MESSAGE
    "message", "dialogs_clear" -> DIALOG
    "ask", "notify_ask" -> QUESTION
    "input" -> INPUT
    "scene", "scene_show", "scene_hide" -> SCENE
    "drawer", "drawer_item" -> DRAWER
    "pixel_color" -> COLOR
    "authenticate", "fingerprint" -> FINGERPRINT
    "chart" -> CHART
    "qr_make", "qr_read" -> QR

    // Akış ve makro
    "if", "elseif", "else" -> BRANCH
    "endif" -> MERGE
    "loop", "while", "foreach", "endloop" -> LOOP
    "continue" -> SKIP
    "stop", "macro_cancel" -> STOP
    "macro_finished" -> FLAG
    "macro_error" -> WARNING
    "group", "trigger_group", "endgroup" -> GROUP
    "label" -> LABEL
    "goto" -> JUMP
    "lock" -> LOCK
    "unlock" -> UNLOCK
    "note" -> NOTE
    "mode", "mode_set" -> MODE
    "log", "log_export" -> LOG
    "macros_export" -> BACKUP
    "macros_import" -> RESTORE

    // Değer ve dosya
    "variable", "set_var" -> VARIABLE
    "del_var", "clear_vars", "file_delete", "macro_delete", "log_clear", "call_log_clear", "app_clear" -> TRASH
    "calc" -> CALC
    "compare" -> COMPARE
    "random" -> DICE
    "text", "overlay_text", "font_scale" -> TEXT
    "json", "javascript", "java" -> CODE
    "list", "choose" -> LIST
    "dict" -> DICT
    "crypto" -> KEY
    "file_write" -> PENCIL
    "file_read", "file_open", "file_opened" -> FILE
    "file_changed", "file_manage", "file_pick" -> FOLDER

    // Kamera, yapay zekâ, ek cihazlar
    "camera", "photo", "photo_take" -> CAMERA
    "video_record" -> VIDEO
    "photo_open_last", "wallpaper", "animation", "find_image", "ai_image" -> IMAGE
    "ai_ask", "ai_text", "ai_macro", "mcp", "assistant", "assistant_set" -> AI
    "plugin", "plugin_run" -> PLUGIN
    "android_auto", "car_mode" -> CAR
    "dock" -> DOCK
    "watch", "watch_button", "watch_do" -> WATCH
    "helper", "adb" -> COMPUTER
    "logcat", "shell" -> TERMINAL
    else -> groupGlyph(Catalog.find(kind, type)?.group.orEmpty())
}

private fun elementGlyph(type: String): Glyph = when (type) {
    "text" -> TEXT
    "button" -> BUTTON
    "input" -> INPUT
    "switch" -> SWITCH
    "slider" -> SLIDER
    "progress" -> PROGRESS
    "image" -> IMAGE
    else -> SCENE
}

fun groupGlyph(group: String): Glyph = when (group) {
    "Zaman" -> CLOCK
    "Takvim, kişiler ve süre" -> CALENDAR
    "Pil ve güç" -> BATTERY
    "Bağlantı" -> WIFI
    "Web ve ağ" -> INTERNET
    "Cihaz" -> SCREEN
    "Cihaz ayarları", "Sistem ayarları" -> SETTINGS
    "Cihaz bilgisi" -> INFO
    "Hareket" -> WALK
    "Ses" -> VOLUME
    "Bildirimler" -> BELL
    "Uygulama ve arama", "Uygulama ve iletişim", "Uygulama ve değişken" -> APP
    "Elle", "Ekranı kullan" -> TAP
    "Ekranda göster" -> DIALOG
    "Ekran" -> LAYERS
    "Ekran öğesi" -> SCENE
    "Dosya", "Dosya ve web" -> FOLDER
    "Kamera, ses ve görüntü" -> CAMERA
    "Değişkenler ve metin" -> VARIABLE
    "Liste ve sözlük" -> LIST
    "Akış" -> BRANCH
    "Grup ve düzen" -> GROUP
    "Makro ve mod" -> MODE
    "Yapay zekâ" -> AI
    "Bilgisayar yardımcısı" -> COMPUTER
    "Ek cihaz ve uygulama" -> WATCH
    else -> MACROS // "Makro yönetimi" ve bilinmeyenler
}

fun Access.glyph(): Glyph = when (this) {
    Access.NOTIFICATION_LISTENER -> BELL
    Access.USAGE -> CHART
    Access.WRITE_SETTINGS -> SETTINGS
    Access.OVERLAY -> LAYERS
    Access.DND -> DND
    Access.BLUETOOTH -> BLUETOOTH
    Access.PHONE_STATE, Access.CALL, Access.ANSWER -> CALL
    Access.LOCATION -> LOCATION
    Access.SMS_RECEIVE, Access.SMS_SEND, Access.SMS_READ -> SMS
    Access.ACCESSIBILITY -> ACCESSIBILITY
    Access.CALENDAR -> CALENDAR
    Access.CONTACTS -> CONTACT
    Access.CALL_LOG -> LOG
    Access.MEDIA -> IMAGE
    Access.CAMERA -> CAMERA
    Access.MICROPHONE -> MIC
    Access.ACTIVITY -> WALK
    Access.BEACON -> HOTSPOT
    Access.ALL_FILES -> FOLDER
    Access.SECURE -> SHIELD
    Access.LOGS -> TERMINAL
    Access.DUMP -> EYE
    Access.HELPER -> COMPUTER
}
