package com.mutx163.qingyu.pages.settings

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.AddCircle
import top.yukonga.miuix.kmp.icon.symbol.AddFolder
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.SmartAlbum
import top.yukonga.miuix.kmp.icon.symbol.All
import top.yukonga.miuix.kmp.icon.symbol.Answer
import top.yukonga.miuix.kmp.icon.symbol.AppRecording
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.Backup
import top.yukonga.miuix.kmp.icon.symbol.BankCardFill
import top.yukonga.miuix.kmp.icon.symbol.Blocklist
import top.yukonga.miuix.kmp.icon.symbol.CallRecording
import top.yukonga.miuix.kmp.icon.symbol.StoreFill
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Close
import top.yukonga.miuix.kmp.icon.symbol.Power
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircleFill
import top.yukonga.miuix.kmp.icon.symbol.ConvertFile
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Create
import top.yukonga.miuix.kmp.icon.symbol.Cut
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Email
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.FileDownloads
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.FolderFill
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.HomeFill
import top.yukonga.miuix.kmp.icon.symbol.HorizontalSplit
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.MapAlbum
import top.yukonga.miuix.kmp.icon.symbol.Merge
import top.yukonga.miuix.kmp.icon.symbol.MessagesFill
import top.yukonga.miuix.kmp.icon.symbol.Mic
import top.yukonga.miuix.kmp.icon.symbol.MicSlash
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.MoreCircle
import top.yukonga.miuix.kmp.icon.symbol.MoveFile
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.NotesFill
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Paste
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Promotions
import top.yukonga.miuix.kmp.icon.symbol.Clock
import top.yukonga.miuix.kmp.icon.symbol.Recording
import top.yukonga.miuix.kmp.icon.symbol.RecordingTape
import top.yukonga.miuix.kmp.icon.symbol.Redo
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Export
import top.yukonga.miuix.kmp.icon.symbol.RemoveContact
import top.yukonga.miuix.kmp.icon.symbol.Rename
import top.yukonga.miuix.kmp.icon.symbol.Replace
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.ReplyAll
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.icon.symbol.RotateLeft
import top.yukonga.miuix.kmp.icon.symbol.Scan
import top.yukonga.miuix.kmp.icon.symbol.ScreenCapture
import top.yukonga.miuix.kmp.icon.symbol.ScreenMirroring
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.SearchDevice
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Sidebar
import top.yukonga.miuix.kmp.icon.symbol.Sort
import top.yukonga.miuix.kmp.icon.symbol.Stopwatch
import top.yukonga.miuix.kmp.icon.symbol.Store
import top.yukonga.miuix.kmp.icon.symbol.TasksFill
import top.yukonga.miuix.kmp.icon.symbol.Calendar1
import top.yukonga.miuix.kmp.icon.symbol.Calendar10
import top.yukonga.miuix.kmp.icon.symbol.Calendar11
import top.yukonga.miuix.kmp.icon.symbol.Calendar12
import top.yukonga.miuix.kmp.icon.symbol.Calendar13
import top.yukonga.miuix.kmp.icon.symbol.Calendar14
import top.yukonga.miuix.kmp.icon.symbol.Calendar15
import top.yukonga.miuix.kmp.icon.symbol.Calendar16
import top.yukonga.miuix.kmp.icon.symbol.Calendar17
import top.yukonga.miuix.kmp.icon.symbol.Calendar18
import top.yukonga.miuix.kmp.icon.symbol.Calendar19
import top.yukonga.miuix.kmp.icon.symbol.Calendar2
import top.yukonga.miuix.kmp.icon.symbol.Calendar20
import top.yukonga.miuix.kmp.icon.symbol.Calendar21
import top.yukonga.miuix.kmp.icon.symbol.Calendar22
import top.yukonga.miuix.kmp.icon.symbol.Calendar23
import top.yukonga.miuix.kmp.icon.symbol.Calendar24
import top.yukonga.miuix.kmp.icon.symbol.Calendar25
import top.yukonga.miuix.kmp.icon.symbol.Calendar26
import top.yukonga.miuix.kmp.icon.symbol.Calendar27
import top.yukonga.miuix.kmp.icon.symbol.Calendar28
import top.yukonga.miuix.kmp.icon.symbol.Calendar29
import top.yukonga.miuix.kmp.icon.symbol.Calendar3
import top.yukonga.miuix.kmp.icon.symbol.Calendar30
import top.yukonga.miuix.kmp.icon.symbol.Calendar31
import top.yukonga.miuix.kmp.icon.symbol.Calendar4
import top.yukonga.miuix.kmp.icon.symbol.Calendar5
import top.yukonga.miuix.kmp.icon.symbol.Calendar6
import top.yukonga.miuix.kmp.icon.symbol.Calendar7
import top.yukonga.miuix.kmp.icon.symbol.Calendar8
import top.yukonga.miuix.kmp.icon.symbol.Calendar9
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.TopDownloads
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.icon.symbol.Trim
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.icon.symbol.Unlock
import top.yukonga.miuix.kmp.icon.symbol.Unpin
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.VerticalSplit
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.icon.symbol.Weeks
import top.yukonga.miuix.kmp.icon.symbol.ClockFill
import top.yukonga.miuix.kmp.icon.symbol.Years
import top.yukonga.miuix.kmp.icon.symbol.ZoomOut

/**
 * 圆钮图标挑选页的「图标名 → 矢量」表。
 *
 * 键表与 [GlassDockIconCatalog.names] 同源：Dart `MiuixIcons.extended.names` /
 * `miuix-icons-android:0.9.4` 的 `extended` 包逐项对应（小驼峰 → 首字母大写）。
 * 为什么不能像 Dart 那样在运行时枚举：Kotlin 侧每个图标是 `MiuixIcons` 的**扩展属性**，
 * AAR 里没有名字注册表，只能在这里建一张显式表。
 *
 * `main` 源集不能依赖 Miuix，所以本文件放在 `composeP1`；页面模型只吃
 * [IconPickerState.names]（来自 [GlassDockIconCatalog]）。
 */
object GlassDockIconVectors {

    /** 名字 → 矢量图标；未知名字返回 null（Dart `byName` 同语义，格子回退加号）。 */
    fun byName(name: String): ImageVector? = ICONS[name]

    private val ICONS: Map<String, ImageVector> = linkedMapOf(
        "add" to MiuixIcons.Symbol.Add.toImageVector(),
        "addCircle" to MiuixIcons.Symbol.AddCircle.toImageVector(),
        "addFolder" to MiuixIcons.Symbol.AddFolder.toImageVector(),
        "alarm" to MiuixIcons.Symbol.Alarm.toImageVector(),
        "album" to MiuixIcons.Symbol.SmartAlbum.toImageVector(),
        "all" to MiuixIcons.Symbol.All.toImageVector(),
        "answer" to MiuixIcons.Symbol.Answer.toImageVector(),
        "appRecording" to MiuixIcons.Symbol.AppRecording.toImageVector(),
        "back" to MiuixIcons.Symbol.Back.toImageVector(),
        "background" to MiuixIcons.Symbol.Background.toImageVector(),
        "backup" to MiuixIcons.Symbol.Backup.toImageVector(),
        "bankCards" to MiuixIcons.Symbol.BankCardFill.toImageVector(),
        "blocklist" to MiuixIcons.Symbol.Blocklist.toImageVector(),
        "callRecording" to MiuixIcons.Symbol.CallRecording.toImageVector(),
        "carrier" to MiuixIcons.Symbol.StoreFill.toImageVector(),
        "chevronBackward" to MiuixIcons.Symbol.ChevronBackward.toImageVector(),
        "chevronForward" to MiuixIcons.Symbol.ChevronForward.toImageVector(),
        "clear" to MiuixIcons.Symbol.Clear.toImageVector(),
        "close" to MiuixIcons.Symbol.Close.toImageVector(),
        "close2" to MiuixIcons.Symbol.Power.toImageVector(),
        "cloudFill" to MiuixIcons.Symbol.CloudFill.toImageVector(),
        "community" to MiuixIcons.Symbol.Community.toImageVector(),
        "contacts" to MiuixIcons.Symbol.Contacts.toImageVector(),
        "contactsBook" to MiuixIcons.Symbol.ContactsCircle.toImageVector(),
        "contactsCircle" to MiuixIcons.Symbol.ContactsCircleFill.toImageVector(),
        "convertFile" to MiuixIcons.Symbol.ConvertFile.toImageVector(),
        "copy" to MiuixIcons.Symbol.Copy.toImageVector(),
        "create" to MiuixIcons.Symbol.Create.toImageVector(),
        "cut" to MiuixIcons.Symbol.Cut.toImageVector(),
        "delete" to MiuixIcons.Symbol.Delete.toImageVector(),
        "download" to MiuixIcons.Symbol.Download.toImageVector(),
        "edit" to MiuixIcons.Symbol.Edit.toImageVector(),
        "email" to MiuixIcons.Symbol.Email.toImageVector(),
        "expandLess" to MiuixIcons.Symbol.ExpandLess.toImageVector(),
        "expandMore" to MiuixIcons.Symbol.ExpandMore.toImageVector(),
        "favorites" to MiuixIcons.Symbol.Favorites.toImageVector(),
        "favoritesFill" to MiuixIcons.Symbol.FavoritesFill.toImageVector(),
        "file" to MiuixIcons.Symbol.File.toImageVector(),
        "fileDownloads" to MiuixIcons.Symbol.FileDownloads.toImageVector(),
        "filter" to MiuixIcons.Symbol.Filter.toImageVector(),
        "folder" to MiuixIcons.Symbol.Folder.toImageVector(),
        "folderFill" to MiuixIcons.Symbol.FolderFill.toImageVector(),
        "forward" to MiuixIcons.Symbol.Forward.toImageVector(),
        "gridView" to MiuixIcons.Symbol.GridView.toImageVector(),
        "help" to MiuixIcons.Symbol.Help.toImageVector(),
        "hide" to MiuixIcons.Symbol.Hide.toImageVector(),
        "home" to MiuixIcons.Symbol.HomeFill.toImageVector(),
        "horizontalSplit" to MiuixIcons.Symbol.HorizontalSplit.toImageVector(),
        "image" to MiuixIcons.Symbol.Image.toImageVector(),
        "import" to MiuixIcons.Symbol.Import.toImageVector(),
        "info" to MiuixIcons.Symbol.Info.toImageVector(),
        "layers" to MiuixIcons.Symbol.Layers.toImageVector(),
        "link" to MiuixIcons.Symbol.Link.toImageVector(),
        "listView" to MiuixIcons.Symbol.ListView.toImageVector(),
        "location" to MiuixIcons.Symbol.Location.toImageVector(),
        "lock" to MiuixIcons.Symbol.Lock.toImageVector(),
        "mapAlbum" to MiuixIcons.Symbol.MapAlbum.toImageVector(),
        "merge" to MiuixIcons.Symbol.Merge.toImageVector(),
        "messages" to MiuixIcons.Symbol.MessagesFill.toImageVector(),
        "mic" to MiuixIcons.Symbol.Mic.toImageVector(),
        "micSlash" to MiuixIcons.Symbol.MicSlash.toImageVector(),
        "mindMap" to MiuixIcons.Symbol.MindMap.toImageVector(),
        "months" to MiuixIcons.Symbol.Months.toImageVector(),
        "more" to MiuixIcons.Symbol.More.toImageVector(),
        "moreCircle" to MiuixIcons.Symbol.MoreCircle.toImageVector(),
        "moveFile" to MiuixIcons.Symbol.MoveFile.toImageVector(),
        "music" to MiuixIcons.Symbol.Music.toImageVector(),
        "notes" to MiuixIcons.Symbol.Notes.toImageVector(),
        "notesFill" to MiuixIcons.Symbol.NotesFill.toImageVector(),
        "ok" to MiuixIcons.Symbol.Ok.toImageVector(),
        "paste" to MiuixIcons.Symbol.Paste.toImageVector(),
        "pause" to MiuixIcons.Symbol.Pause.toImageVector(),
        "phone" to MiuixIcons.Symbol.Phone.toImageVector(),
        "photos" to MiuixIcons.Symbol.Photos.toImageVector(),
        "pin" to MiuixIcons.Symbol.Pin.toImageVector(),
        "play" to MiuixIcons.Symbol.Play.toImageVector(),
        "playlist" to MiuixIcons.Symbol.Playlist.toImageVector(),
        "promotions" to MiuixIcons.Symbol.Promotions.toImageVector(),
        "recent" to MiuixIcons.Symbol.Clock.toImageVector(),
        "recording" to MiuixIcons.Symbol.Recording.toImageVector(),
        "recordingTape" to MiuixIcons.Symbol.RecordingTape.toImageVector(),
        "redo" to MiuixIcons.Symbol.Redo.toImageVector(),
        "refresh" to MiuixIcons.Symbol.Refresh.toImageVector(),
        "remove" to MiuixIcons.Symbol.Export.toImageVector(),
        "removeContact" to MiuixIcons.Symbol.RemoveContact.toImageVector(),
        "rename" to MiuixIcons.Symbol.Rename.toImageVector(),
        "replace" to MiuixIcons.Symbol.Replace.toImageVector(),
        "reply" to MiuixIcons.Symbol.Messages.toImageVector(),
        "replyAll" to MiuixIcons.Symbol.ReplyAll.toImageVector(),
        "report" to MiuixIcons.Symbol.Report.toImageVector(),
        "reset" to MiuixIcons.Symbol.Reset.toImageVector(),
        "rotateLeft" to MiuixIcons.Symbol.RotateLeft.toImageVector(),
        "scan" to MiuixIcons.Symbol.Scan.toImageVector(),
        "screenCapture" to MiuixIcons.Symbol.ScreenCapture.toImageVector(),
        "screenMirroring" to MiuixIcons.Symbol.ScreenMirroring.toImageVector(),
        "search" to MiuixIcons.Symbol.Search.toImageVector(),
        "searchDevice" to MiuixIcons.Symbol.SearchDevice.toImageVector(),
        "selectAll" to MiuixIcons.Symbol.SelectAll.toImageVector(),
        "send" to MiuixIcons.Symbol.Send.toImageVector(),
        "settings" to MiuixIcons.Symbol.Settings.toImageVector(),
        "share" to MiuixIcons.Symbol.Share.toImageVector(),
        "show" to MiuixIcons.Symbol.Show.toImageVector(),
        "sidebar" to MiuixIcons.Symbol.Sidebar.toImageVector(),
        "sort" to MiuixIcons.Symbol.Sort.toImageVector(),
        "stopwatch" to MiuixIcons.Symbol.Stopwatch.toImageVector(),
        "store" to MiuixIcons.Symbol.Store.toImageVector(),
        "tasks" to MiuixIcons.Symbol.TasksFill.toImageVector(),
        "th1" to MiuixIcons.Symbol.Calendar1.toImageVector(),
        "th10" to MiuixIcons.Symbol.Calendar10.toImageVector(),
        "th11" to MiuixIcons.Symbol.Calendar11.toImageVector(),
        "th12" to MiuixIcons.Symbol.Calendar12.toImageVector(),
        "th13" to MiuixIcons.Symbol.Calendar13.toImageVector(),
        "th14" to MiuixIcons.Symbol.Calendar14.toImageVector(),
        "th15" to MiuixIcons.Symbol.Calendar15.toImageVector(),
        "th16" to MiuixIcons.Symbol.Calendar16.toImageVector(),
        "th17" to MiuixIcons.Symbol.Calendar17.toImageVector(),
        "th18" to MiuixIcons.Symbol.Calendar18.toImageVector(),
        "th19" to MiuixIcons.Symbol.Calendar19.toImageVector(),
        "th2" to MiuixIcons.Symbol.Calendar2.toImageVector(),
        "th20" to MiuixIcons.Symbol.Calendar20.toImageVector(),
        "th21" to MiuixIcons.Symbol.Calendar21.toImageVector(),
        "th22" to MiuixIcons.Symbol.Calendar22.toImageVector(),
        "th23" to MiuixIcons.Symbol.Calendar23.toImageVector(),
        "th24" to MiuixIcons.Symbol.Calendar24.toImageVector(),
        "th25" to MiuixIcons.Symbol.Calendar25.toImageVector(),
        "th26" to MiuixIcons.Symbol.Calendar26.toImageVector(),
        "th27" to MiuixIcons.Symbol.Calendar27.toImageVector(),
        "th28" to MiuixIcons.Symbol.Calendar28.toImageVector(),
        "th29" to MiuixIcons.Symbol.Calendar29.toImageVector(),
        "th3" to MiuixIcons.Symbol.Calendar3.toImageVector(),
        "th30" to MiuixIcons.Symbol.Calendar30.toImageVector(),
        "th31" to MiuixIcons.Symbol.Calendar31.toImageVector(),
        "th4" to MiuixIcons.Symbol.Calendar4.toImageVector(),
        "th5" to MiuixIcons.Symbol.Calendar5.toImageVector(),
        "th6" to MiuixIcons.Symbol.Calendar6.toImageVector(),
        "th7" to MiuixIcons.Symbol.Calendar7.toImageVector(),
        "th8" to MiuixIcons.Symbol.Calendar8.toImageVector(),
        "th9" to MiuixIcons.Symbol.Calendar9.toImageVector(),
        "theme" to MiuixIcons.Symbol.Theme.toImageVector(),
        "timer" to MiuixIcons.Symbol.Timer.toImageVector(),
        "topDownloads" to MiuixIcons.Symbol.TopDownloads.toImageVector(),
        "translate" to MiuixIcons.Symbol.Translate.toImageVector(),
        "trim" to MiuixIcons.Symbol.Trim.toImageVector(),
        "tune" to MiuixIcons.Symbol.Tune.toImageVector(),
        "undo" to MiuixIcons.Symbol.Undo.toImageVector(),
        "unlock" to MiuixIcons.Symbol.Unlock.toImageVector(),
        "unpin" to MiuixIcons.Symbol.Unpin.toImageVector(),
        "update" to MiuixIcons.Symbol.Update.toImageVector(),
        "uploadCloud" to MiuixIcons.Symbol.UploadCloud.toImageVector(),
        "verticalSplit" to MiuixIcons.Symbol.VerticalSplit.toImageVector(),
        "volumeOff" to MiuixIcons.Symbol.VolumeOff.toImageVector(),
        "volumeUp" to MiuixIcons.Symbol.VolumeUp.toImageVector(),
        "weeks" to MiuixIcons.Symbol.Weeks.toImageVector(),
        "worldClock" to MiuixIcons.Symbol.ClockFill.toImageVector(),
        "years" to MiuixIcons.Symbol.Years.toImageVector(),
        "zoomOut" to MiuixIcons.Symbol.ZoomOut.toImageVector(),
    )
}
