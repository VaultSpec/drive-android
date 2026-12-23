package com.vaultspec.drive.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Lucide icons (ISC licence, https://lucide.dev; licence in ICONS.md): the same icons as the web app (lucide-react),
 * stroke 2 on a 24 grid with round caps and joins. `Icon(…, tint = …)` colours them. Generated from lucide-react's
 * icon data (the version Drive web uses) by converting circles, rects, lines and polylines to paths.
 */
object Lucide {
    private fun icon(name: String, d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(PathParser().parsePathString(d).toNodes(), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                     strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            .build()

    val ArrowLeft: ImageVector by lazy { icon("arrow-left", "M0 0m12 19-7-7 7-7 M19 12H5") }
    val Check: ImageVector by lazy { icon("check", "M20 6 9 17l-5-5") }
    val ChevronDown: ImageVector by lazy { icon("chevron-down", "M0 0m6 9 6 6 6-6") }
    val ChevronLeft: ImageVector by lazy { icon("chevron-left", "M0 0m15 18-6-6 6-6") }
    val ChevronRight: ImageVector by lazy { icon("chevron-right", "M0 0m9 18 6-6-6-6") }
    val CircleAlert: ImageVector by lazy { icon("circle-alert", "M2,12a10,10 0 1,0 20,0a10,10 0 1,0 -20,0 M12,8L12,12 M12,16L12.01,16") }
    val Clock: ImageVector by lazy { icon("clock", "M2,12a10,10 0 1,0 20,0a10,10 0 1,0 -20,0 M12 6v6l4 2") }
    val Copy: ImageVector by lazy { icon("copy", "M10,8h10a2,2 0 0 1 2,2v10a2,2 0 0 1 -2,2h-10a2,2 0 0 1 -2,-2v-10a2,2 0 0 1 2,-2Z M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2") }
    val Download: ImageVector by lazy { icon("download", "M12 15V3 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M0 0m7 10 5 5 5-5") }
    val Eye: ImageVector by lazy { icon("eye", "M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0 M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0") }
    val EyeOff: ImageVector by lazy { icon("eye-off", "M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.8 10.8 0 0 1-1.444 2.49 M14.084 14.158a3 3 0 0 1-4.242-4.242 M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143 M0 0m2 2 20 20") }
    val File: ImageVector by lazy { icon("file", "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z M14 2v5a1 1 0 0 0 1 1h5") }
    val FileArchive: ImageVector by lazy { icon("file-archive", "M13.659 22H18a2 2 0 0 0 2-2V8a2.4 2.4 0 0 0-.706-1.706l-3.588-3.588A2.4 2.4 0 0 0 14 2H6a2 2 0 0 0-2 2v11.5 M14 2v5a1 1 0 0 0 1 1h5 M8 12v-1 M8 18v-2 M8 7V6 M6,20a2,2 0 1,0 4,0a2,2 0 1,0 -4,0") }
    val FileImage: ImageVector by lazy { icon("file-image", "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z M14 2v5a1 1 0 0 0 1 1h5 M8,12a2,2 0 1,0 4,0a2,2 0 1,0 -4,0 M0 0m20 17-1.296-1.296a2.41 2.41 0 0 0-3.408 0L9 22") }
    val FileSpreadsheet: ImageVector by lazy { icon("file-spreadsheet", "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z M14 2v5a1 1 0 0 0 1 1h5 M8 13h2 M14 13h2 M8 17h2 M14 17h2") }
    val FileText: ImageVector by lazy { icon("file-text", "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z M14 2v5a1 1 0 0 0 1 1h5 M10 9H8 M16 13H8 M16 17H8") }
    val FileVideo: ImageVector by lazy { icon("file-video", "M6 22a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h8a2.4 2.4 0 0 1 1.704.706l3.588 3.588A2.4 2.4 0 0 1 20 8v12a2 2 0 0 1-2 2z M14 2v5a1 1 0 0 0 1 1h5 M15.033 13.44a.647.647 0 0 1 0 1.12l-4.065 2.352a.645.645 0 0 1-.968-.56v-4.704a.645.645 0 0 1 .967-.56z") }
    val Folder: ImageVector by lazy { icon("folder", "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z") }
    val FolderClosed: ImageVector by lazy { icon("folder-closed", "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z M2 10h20") }
    val FolderInput: ImageVector by lazy { icon("folder-input", "M2 13h8 M2 9V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H20a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-1 M0 0m7 16 3-3-3-3") }
    val FolderPlus: ImageVector by lazy { icon("folder-plus", "M12 10v6 M9 13h6 M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z") }
    val FolderUp: ImageVector by lazy { icon("folder-up", "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2Z M12 10v6 M0 0m9 13 3-3 3 3") }
    val Grid2x2: ImageVector by lazy { icon("grid-2x2", "M12 3v18 M3 12h18 M5,3h14a2,2 0 0 1 2,2v14a2,2 0 0 1 -2,2h-14a2,2 0 0 1 -2,-2v-14a2,2 0 0 1 2,-2Z") }
    val History: ImageVector by lazy { icon("history", "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5 M12 7v5l4 2") }
    val Link2: ImageVector by lazy { icon("link-2", "M9 17H7A5 5 0 0 1 7 7h2 M15 7h2a5 5 0 1 1 0 10h-2 M8,12L16,12") }
    val List: ImageVector by lazy { icon("list", "M3 5h.01 M3 12h.01 M3 19h.01 M8 5h13 M8 12h13 M8 19h13") }
    val Lock: ImageVector by lazy { icon("lock", "M5,11h14a2,2 0 0 1 2,2v7a2,2 0 0 1 -2,2h-14a2,2 0 0 1 -2,-2v-7a2,2 0 0 1 2,-2Z M7 11V7a5 5 0 0 1 10 0v4") }
    val LockKeyhole: ImageVector by lazy { icon("lock-keyhole", "M11,16a1,1 0 1,0 2,0a1,1 0 1,0 -2,0 M5,10h14a2,2 0 0 1 2,2v8a2,2 0 0 1 -2,2h-14a2,2 0 0 1 -2,-2v-8a2,2 0 0 1 2,-2Z M7 10V7a5 5 0 0 1 10 0v3") }
    val LogOut: ImageVector by lazy { icon("log-out", "M0 0m16 17 5-5-5-5 M21 12H9 M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4") }
    val Menu: ImageVector by lazy { icon("menu", "M4 5h16 M4 12h16 M4 19h16") }
    val Monitor: ImageVector by lazy { icon("monitor", "M4,3h16a2,2 0 0 1 2,2v10a2,2 0 0 1 -2,2h-16a2,2 0 0 1 -2,-2v-10a2,2 0 0 1 2,-2Z M8,21L16,21 M12,17L12,21") }
    val Moon: ImageVector by lazy { icon("moon", "M20.985 12.486a9 9 0 1 1-9.473-9.472c.405-.022.617.46.402.803a6 6 0 0 0 8.268 8.268c.344-.215.825-.004.803.401") }
    val Ellipsis: ImageVector by lazy { icon("ellipsis", "M11,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0 M18,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0 M4,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0") }
    val EllipsisVertical: ImageVector by lazy { icon("ellipsis-vertical", "M11,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0 M11,5a1,1 0 1,0 2,0a1,1 0 1,0 -2,0 M11,19a1,1 0 1,0 2,0a1,1 0 1,0 -2,0") }
    val Music: ImageVector by lazy { icon("music", "M21 16V3a1 1 0 0 0-1.28-.96l-10 2.917a1 1 0 0 0-.72.96V19 M15,16a3,3 0 1,0 6,0a3,3 0 1,0 -6,0 M3,19a3,3 0 1,0 6,0a3,3 0 1,0 -6,0") }
    val Pencil: ImageVector by lazy { icon("pencil", "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z M0 0m15 5 4 4") }
    val Plus: ImageVector by lazy { icon("plus", "M5 12h14 M12 5v14") }
    val RotateCcw: ImageVector by lazy { icon("rotate-ccw", "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5") }
    val RotateCw: ImageVector by lazy { icon("rotate-cw", "M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8 M21 3v5h-5") }
    val Search: ImageVector by lazy { icon("search", "M0 0m21 21-4.34-4.34 M3,11a8,8 0 1,0 16,0a8,8 0 1,0 -16,0") }
    val Share2: ImageVector by lazy { icon("share-2", "M15,5a3,3 0 1,0 6,0a3,3 0 1,0 -6,0 M3,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0 M15,19a3,3 0 1,0 6,0a3,3 0 1,0 -6,0 M8.59,13.51L15.42,17.49 M15.41,6.51L8.59,10.49") }
    val Star: ImageVector by lazy { icon("star", "M11.525 2.295a.53.53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166.756a.53.53 0 0 1 .294.904l-3.736 3.638a2.12 2.12 0 0 0-.611 1.878l.882 5.14a.53.53 0 0 1-.771.56l-4.618-2.428a2.12 2.12 0 0 0-1.973 0L6.396 21.01a.53.53 0 0 1-.77-.56l.881-5.139a2.12 2.12 0 0 0-.611-1.879L2.16 9.795a.53.53 0 0 1 .294-.906l5.165-.755a2.12 2.12 0 0 0 1.597-1.16z") }
    val Sun: ImageVector by lazy { icon("sun", "M8,12a4,4 0 1,0 8,0a4,4 0 1,0 -8,0 M12 2v2 M12 20v2 M0 0m4.93 4.93 1.41 1.41 M0 0m17.66 17.66 1.41 1.41 M2 12h2 M20 12h2 M0 0m6.34 17.66-1.41 1.41 M0 0m19.07 4.93-1.41 1.41") }
    val Trash2: ImageVector by lazy { icon("trash-2", "M10 11v6 M14 11v6 M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6 M3 6h18 M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2") }
    val Upload: ImageVector by lazy { icon("upload", "M12 3v12 M0 0m17 8-5-5-5 5 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4") }
    val Users: ImageVector by lazy { icon("users", "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2 M16 3.128a4 4 0 0 1 0 7.744 M22 21v-2a4 4 0 0 0-3-3.87 M5,7a4,4 0 1,0 8,0a4,4 0 1,0 -8,0") }
    val X: ImageVector by lazy { icon("x", "M18 6 6 18 M0 0m6 6 12 12") }
    val FingerprintPattern: ImageVector by lazy { icon("fingerprint-pattern", "M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4 M14 13.12c0 2.38 0 6.38-1 8.88 M17.29 21.02c.12-.6.43-2.3.5-3.02 M2 12a10 10 0 0 1 18-6 M2 16h.01 M21.8 16c.2-2 .131-5.354 0-6 M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2 M8.65 22c.21-.66.45-1.32.57-2 M9 6.8a6 6 0 0 1 9 5.2v2") }
    val KeyRound: ImageVector by lazy { icon("key-round", "M2.586 17.414A2 2 0 0 0 2 18.828V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h1a1 1 0 0 0 1-1v-1a1 1 0 0 1 1-1h.172a2 2 0 0 0 1.414-.586l.814-.814a6.5 6.5 0 1 0-4-4z M16,7.5a0.5,0.5 0 1,0 1,0a0.5,0.5 0 1,0 -1,0") }
    val CloudOff: ImageVector by lazy { icon("cloud-off", "M10.94 5.274A7 7 0 0 1 15.71 10h1.79a4.5 4.5 0 0 1 4.222 6.057 M18.796 18.81A4.5 4.5 0 0 1 17.5 19H9A7 7 0 0 1 5.79 5.78 M0 0m2 2 20 20") }
    val Camera: ImageVector by lazy { icon("camera", "M13.997 4a2 2 0 0 1 1.76 1.05l.486.9A2 2 0 0 0 18.003 7H20a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2h1.997a2 2 0 0 0 1.759-1.048l.489-.904A2 2 0 0 1 10.004 4z M9,13a3,3 0 1,0 6,0a3,3 0 1,0 -6,0") }
    val ImageUp: ImageVector by lazy { icon("image-up", "M10.3 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v10l-3.1-3.1a2 2 0 0 0-2.814.014L6 21 M0 0m14 19.5 3-3 3 3 M17 22v-5.5 M7,9a2,2 0 1,0 4,0a2,2 0 1,0 -4,0") }
    val HardDrive: ImageVector by lazy { icon("hard-drive", "M10 16h.01 M2.212 11.577a2 2 0 0 0-.212.896V18a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-5.527a2 2 0 0 0-.212-.896L18.55 5.11A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z M21.946 12.013H2.054 M6 16h.01") }
    val Wifi: ImageVector by lazy { icon("wifi", "M12 20h.01 M2 8.82a15 15 0 0 1 20 0 M5 12.859a10 10 0 0 1 14 0 M8.5 16.429a5 5 0 0 1 7 0") }
    val Settings: ImageVector by lazy { icon("settings", "M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915 M9,12a3,3 0 1,0 6,0a3,3 0 1,0 -6,0") }
    val CircleCheck: ImageVector by lazy { icon("circle-check", "M2,12a10,10 0 1,0 20,0a10,10 0 1,0 -20,0 M0 0m16 9-5.5 5.5L8 12") }
    val CloudUpload: ImageVector by lazy { icon("cloud-upload", "M12 13v8 M5 16.75A7 7 0 1 1 15.71 9h1.79a4.5 4.5 0 0 1 1.5 8.742 M0 0m9 16 3-3 3 3") }
    val RefreshCw: ImageVector by lazy { icon("refresh-cw", "M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8 M21 3v5h-5 M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16 M8 16H3v5") }
    val User: ImageVector by lazy { icon("user", "M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2 M8,7a4,4 0 1,0 8,0a4,4 0 1,0 -8,0") }
    val Info: ImageVector by lazy { icon("info", "M2,12a10,10 0 1,0 20,0a10,10 0 1,0 -20,0 M12 16v-4 M12 8h.01") }
    val ShieldAlert: ImageVector by lazy { icon("shield-alert", "M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z M12 8v4 M12 16h.01") }

}
