package com.mutx163.qingyu.pages.timetable

import com.mutx163.qingyu.core.TimetableProfileDraft
import com.mutx163.qingyu.app.AppGlobalSettingsStore
import com.mutx163.qingyu.app.TimetableHostLogic
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.weather.BingWallpaperPrefs
import com.mutx163.qingyu.weather.WallpaperEvictionSources
import java.io.File
import java.time.LocalDateTime
import java.util.UUID
import java.util.logging.Logger

/**
 * 课表档案动作的结果（纯数据，不含 Compose）。
 *
 * 页面的六个回调都是 `() -> Unit`，宿主拿不到「成没成 / 该弹什么 toast」。
 * 控制器把这件事显式化：宿主只需 `controller.xxx(...).toastOrNull()` 取出文案交给页面。
 */
sealed interface TimetableProfileActionResult {

    /** 成功：屏上应弹的成功 toast（逐字取 [TimetableStrings] 的 ARB 文案）。 */
    data class Success(val toast: String) : TimetableProfileActionResult

    /**
     * 守卫拦截 / 空操作：仓储**没有被改动**。
     * [message] 非空时宿主应作为提示弹出（如「至少保留一个课表」）；null 表示无需提示。
     */
    data class Rejected(val message: String? = null) : TimetableProfileActionResult

    /** 落盘失败：仓储已回滚、未通知（见 [TimetableRepository.replaceAllProfiles] 失败语义）。 */
    data class Failed(val message: String) : TimetableProfileActionResult
}

/** 给宿主用的便捷取值：成功 toast / 拒绝提示 / 失败提示，无需提示时返回 null。 */
fun TimetableProfileActionResult.toastOrNull(): String? = when (this) {
    is TimetableProfileActionResult.Success -> toast
    is TimetableProfileActionResult.Rejected -> message
    is TimetableProfileActionResult.Failed -> message
}

/**
 * 「课表管理」页（[TimetableProfilesPage]）的**仓储接线控制器**（纯逻辑，零 Compose / 零 Android）。
 *
 * [prepareProfile] 只生成草稿。确认新建或复制后，档案、作息、周次与激活状态一起提交。
 * - **切换**：目标是情侣导入档 / 不存在 / 已是当前档 → 不切（`switchProfile` :2011-2020）。
 * - **重命名**：名称 trim；空名或与原值相同 → 不动（`renameProfile` :2058-2083 + 屏侧守卫）。
 * - **复制**：使用确认的名称，未提供时追加「 副本」，复制品成为激活档。
 * - **删除**：至少保留一份（`_profiles.length <= 1` 拒）；拒删情侣导入档；删的是激活档时
 *   自动激活「第一份非情侣导入档」，且**必须存在**这样的回退档（`deleteProfile` :2085-2159）。
 *   删除成功后**只在这一次流程里**回收该档案的独占用图（判定在
 *   [WallpaperEvictionSources.planProfileDeletionReclaim]）：引用来源读不到 / 读不懂时
 *   一张都不删；删文件失败只记日志，不影响档案删除结果。
 * - **清空**：只清当前激活档；课全删、挂在课上的作业（`courseId != null`）一并删，
 *   **手写作业（courseId == null）与考试保留**（`timetable_course_service.dart:460-497`，
 *   考试不清是有意为之）。
 *
 * ## 依赖注入（可测性）
 *
 * [idFactory] / [clock] 可注入，单测才能断言「新档 id / 名称 / 激活态」而不靠随机与实时钟。
 */
class TimetableProfilesController(
    private val repository: TimetableRepository,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> LocalDateTime = { LocalDateTime.now() },
    private val onProfileActivated: ((String?) -> Unit)? = null,
) {

    private val snapshot: TimetableSnapshot get() = repository.snapshot

    /** 当前展示条目：把仓储里的真实档案映射成渲染条目（课程数取 `courses.size`）。 */
    fun items(): List<TimetableProfileItem> {
        val snap = snapshot
        val partnerBound = hasPartnerBinding()
        return snap.profiles
            // 孤儿对方档（有 `partner-imported` 档案、本机却没有任何绑定）不给用户看：
            // 它在 App 里既显示不出内容、又切不走，留在列表里只会让人以为数据坏了。
            // 这里只**隐藏**、不落盘删（绑定键被坏值留档清掉时档案还能救；
            // 真恢复场景由 `TimetableSnapshotBridge.applySnapshot` 在写入前一并剔掉）。
            .filterNot { isOrphanPartnerProfile(it, partnerBound) }
            .map { buildItem(it, snap) }
    }

    fun prepareProfile(name: String): TimetableProfileDraft {
        val snap = snapshot
        val scheme = TimetableHostLogic.resolveActiveTimeScheme(snap.timeSchemes, snap.activeTimeSchemeId)
        return TimetableProfileDraft(
            id = idFactory(),
            name = name.trim().ifEmpty { TimetableStrings.unnamedTimetableProfile.text },
            sourceProfileId = snap.activeProfileId,
            settings = TimetableSettings(
                sections = (scheme?.sections ?: snap.settings.sections).toList(),
                activeTimeSchemeId = scheme?.id,
            ),
        )
    }

    fun createProfile(name: String) = createProfile(prepareProfile(name))

    fun createProfile(draft: TimetableProfileDraft): TimetableProfileActionResult {
        val snap = snapshot
        if (snap.profiles.any { it.id == draft.id }) return TimetableProfileActionResult.Rejected()
        val now = clock()
        val newProfile = TimetableProfile(
            id = draft.id,
            name = draft.name,
            settings = draft.settings,
            currentWeek = 1L,
            createdAt = now,
            lastUsedAt = now,
        )
        return addProfile(snap, newProfile, TimetableStrings.formatCreatedProfile(draft.name))
    }

    /** 切换激活课表：情侣导入 / 不存在 / 已是当前 → 拒绝，否则切并落盘激活 id。 */
    fun switchProfile(id: String): TimetableProfileActionResult {
        val snap = snapshot
        val target = snap.profiles.firstOrNull { it.id == id }
            ?: return TimetableProfileActionResult.Rejected()
        if (target.isPartnerImported) {
            return TimetableProfileActionResult.Rejected()
        }
        if (id == snap.activeProfileId) {
            return TimetableProfileActionResult.Rejected()
        }
        return try {
            // 切档 = 换激活 id + 把**档案级**核心设置（开学日/周次/节次）换成目标档那份。
            // 44 个整机级偏好**不随切档变**（Dart 2026-09-22 明确否掉，`_applyProfileState` 只叠
            // 目标档的档案级字段；整机偏好真源在 `app_global_settings_v1`，见 [AppGlobalSettingsStore]）。
            // 仓储的 setActiveProfile 只换 id，档案级设置会留在旧档，所以走这一次整份替换入口。
            // 当前周同样按**目标档**的开学日重算（不能带着上一份课表的周数）。
            // Dart `switchProfile:2034` 带 `touchLastUsedAt: true`：目标档的「最近使用」要刷新，
            // 一并塞进同一次整份替换里，保持「一次写 + 一次通知」。
            val now = clock()
            val nextProfiles = snap.profiles.map { profile ->
                if (profile.id == id) profile.copy(lastUsedAt = now) else profile
            }
            repository.replaceAllProfilesAndSettings(
                profiles = nextProfiles,
                activeProfileId = id,
                settings = target.settings,
                currentWeek = currentWeekFor(target),
            )
            onProfileActivated?.invoke(id)
            TimetableProfileActionResult.Success(TimetableStrings.formatSwitchedToProfile(target.name))
        } catch (_: Exception) {
            TimetableProfileActionResult.Failed(TimetableStrings.saveFailed.text)
        }
    }

    /** 重命名：名称 trim；空名 / 与原值相同 / 情侣导入 → 不动。 */
    fun renameProfile(id: String, newName: String): TimetableProfileActionResult {
        val snap = snapshot
        val target = snap.profiles.firstOrNull { it.id == id }
            ?: return TimetableProfileActionResult.Rejected()
        if (target.isPartnerImported) {
            return TimetableProfileActionResult.Rejected()
        }
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == target.name) {
            return TimetableProfileActionResult.Rejected()
        }
        val newProfiles = snap.profiles.map { if (it.id == id) it.copy(name = trimmed) else it }
        return write(
            profiles = newProfiles,
            activeProfileId = snap.activeProfileId,
            failureMessage = TimetableStrings.saveFailed.text,
        ) { TimetableStrings.formatRenamedProfile(trimmed) }
    }

    fun duplicateProfile(id: String, name: String = ""): TimetableProfileActionResult {
        val snap = snapshot
        val source = snap.profiles.firstOrNull { it.id == id }
            ?: return TimetableProfileActionResult.Rejected()
        if (source.isPartnerImported) {
            return TimetableProfileActionResult.Rejected()
        }
        val now = clock()
        val copy = source.copy(
            id = idFactory(),
            name = name.trim().ifEmpty { "${source.name} 副本" },
            createdAt = now,
            lastUsedAt = now,
        )
        return addProfile(snap, copy, TimetableStrings.copiedCurrentTimetable.text, source.id)
    }

    /** 清空当前课表：只清激活档；课全删、挂课作业删、手写作业与考试保留。 */
    fun clearCourses(id: String): TimetableProfileActionResult {
        val snap = snapshot
        val target = snap.profiles.firstOrNull { it.id == id }
            ?: return TimetableProfileActionResult.Rejected()
        if (target.isPartnerImported || id != snap.activeProfileId) {
            return TimetableProfileActionResult.Rejected()
        }
        if (target.courses.isEmpty()) {
            return TimetableProfileActionResult.Rejected(TimetableStrings.noCoursesInCurrentProfile.text)
        }
        val remainingTasks = target.tasks.filter { it.courseId == null }
        return try {
            repository.replaceActiveProfileContent(
                courses = emptyList(),
                tasks = remainingTasks,
                exams = target.exams,
            )
            TimetableProfileActionResult.Success(TimetableStrings.formatClearedProfile(target.name))
        } catch (_: Exception) {
            TimetableProfileActionResult.Failed(TimetableStrings.clearFailed.text)
        }
    }

    /**
     * 删除课表：至少留一份、拒删**仍有绑定**的情侣导入档；删激活档时自动激活第一份
     * 非情侣导入档。
     *
     * 2026-11-05（S1 自愈）：情侣导入档以前无条件拒删，于是「恢复备份后留下的孤儿档」
     * 永远删不掉。现在**没有绑定**的情侣档可以删（它就是孤儿），仍有绑定的照旧拒删——
     * 解绑入口在情侣页，删档入口在这里，两者不该互相顶牛。
     */
    fun deleteProfile(id: String): TimetableProfileActionResult {
        val snap = snapshot
        if (snap.profiles.size <= 1) {
            return TimetableProfileActionResult.Rejected(TimetableStrings.keepAtLeastOneProfile.text)
        }
        val target = snap.profiles.firstOrNull { it.id == id }
            ?: return TimetableProfileActionResult.Rejected()
        val orphanPartner = isOrphanPartnerProfile(target, hasPartnerBinding())
        if (target.isPartnerImported && !orphanPartner) {
            return TimetableProfileActionResult.Rejected()
        }
        val isActive = id == snap.activeProfileId
        // 回退档必须是非情侣导入档（Dart :2099-2108）：否则删完没有可工作的课表。
        val fallbacks = snap.profiles.filter { it.id != id && !it.isPartnerImported }
        if (isActive && fallbacks.isEmpty()) {
            return TimetableProfileActionResult.Rejected(TimetableStrings.keepAtLeastOneProfile.text)
        }
        val remaining = snap.profiles.filter { it.id != id }
        val newActiveId = if (isActive) fallbacks.first().id else snap.activeProfileId
        // 回收候选必须取**删除前**那份档案的壁纸（删完就从盘上消失了）。
        val profilesJsonBefore = readRawJson(TimetableStore.KEY_PROFILES)
        // 删激活档会自动换档，全局设置要跟着回退档走（Dart 删档后同样 `_applyProfileState`）。
        val nextActive = remaining.firstOrNull { it.id == newActiveId }
        val result = write(
            profiles = remaining,
            activeProfileId = newActiveId,
            failureMessage = TimetableStrings.deleteFailed.text,
            settings = nextActive?.settings,
            currentWeek = nextActive?.let { currentWeekFor(it) },
        ) { TimetableStrings.formatDeletedProfile(target.name) }
        // 只在**档案真的删掉之后**回收；落盘失败（Failed）时档案还在，一张都不动。
        if (result is TimetableProfileActionResult.Success) {
            reclaimDeletedProfileWallpaper(id, profilesJsonBefore)
        }
        return result
    }

    // ---------- 内部 ----------

    /** 一次读原始串的结果：区分「键不存在（null）」与「读操作失败」。 */
    private data class RawRead(val value: String?, val ok: Boolean)

    /**
     * 读盘上原始串。
     *
     * 读失败不能当成「没有值」——那会让回收把「读不到引用」误判成「谁都没在用」。
     * 所以把成败单独带回来，由 [reclaimDeletedProfileWallpaper] 决定跳过。
     */
    private fun readRawJson(key: String): RawRead = try {
        RawRead(repository.rawStoredJson(key), ok = true)
    } catch (error: Exception) {
        LOGGER.warning("read raw settings failed: key=$key, error=$error")
        RawRead(null, ok = false)
    }

    /**
     * 删档案后的**独占用图回收**——本功能唯一的触发点。
     *
     * 候选只来自「刚被删掉的那份档案」；不扫描全盘、不在启动 / 后台触发。
     * 任一引用来源读不到或读不懂时一张都不删，只记日志（判定在
     * [WallpaperEvictionSources.planProfileDeletionReclaim]）。
     *
     * 删文件失败**不影响**档案删除结果：档案已经落盘成功，这里每一步都吞掉异常、只留日志。
     */
    private fun reclaimDeletedProfileWallpaper(
        deletedProfileId: String,
        profilesJsonBefore: RawRead,
    ) {
        if (!profilesJsonBefore.ok) {
            LOGGER.info("skip wallpaper reclaim: profiles before unreadable")
            return
        }
        val profilesAfter = readRawJson(TimetableStore.KEY_PROFILES)
        val settings = readRawJson(TimetableStore.KEY_SETTINGS)
        val ledger = readRawJson(BingWallpaperPrefs.LEDGER)
        if (!profilesAfter.ok || !settings.ok || !ledger.ok) {
            LOGGER.info(
                "skip wallpaper reclaim: source unreadable " +
                    "(profiles=${profilesAfter.ok}, settings=${settings.ok}, ledger=${ledger.ok})",
            )
            return
        }
        val plan = try {
            WallpaperEvictionSources.planProfileDeletionReclaim(
                deletedProfileId = deletedProfileId,
                profilesJsonBefore = profilesJsonBefore.value,
                profilesJsonAfter = profilesAfter.value,
                settingsJson = settings.value,
                ledgerJson = ledger.value,
            )
        } catch (error: Exception) {
            LOGGER.warning("skip wallpaper reclaim: plan failed, error=$error")
            return
        }
        if (!plan.referencesKnown) {
            LOGGER.info(
                "skip wallpaper reclaim: references unreadable, " +
                    "candidates=${plan.candidatePaths}",
            )
            return
        }
        for (path in plan.deletablePaths) {
            val deleted = try {
                File(path).delete()
            } catch (error: Exception) {
                LOGGER.warning("wallpaper file was not deleted: $path, error=$error")
                false
            }
            if (!deleted) LOGGER.warning("wallpaper file was not deleted: $path")
        }
    }

    /**
     * 统一的「整份替换 + 落盘」：成功才取成功文案；落盘抛错 → [TimetableProfileActionResult.Failed]。
     *
     * [settings] 非空时走 `replaceAllProfilesAndSettings`：切档/新建/复制/删档回退会换激活档，
     * 全局设置必须**同步**换成新激活档的那份（Dart `_applyProfileState`，
     * `timetable_provider.dart:1139-1152`）。只换 `activeProfileId` 会出现
     * 「课程是新档的、学期/作息还是旧档的」。两次写入合并成一次，监听者只收一次通知。
     */
    private inline fun write(
        profiles: List<TimetableProfile>,
        activeProfileId: String?,
        failureMessage: String,
        settings: TimetableSettings? = null,
        currentWeek: Int? = null,
        successMessage: () -> String,
    ): TimetableProfileActionResult = try {
        if (settings != null) {
            repository.replaceAllProfilesAndSettings(profiles, activeProfileId, settings, currentWeek)
        } else {
            repository.replaceAllProfiles(profiles, activeProfileId)
        }
        onProfileActivated?.invoke(activeProfileId)
        TimetableProfileActionResult.Success(successMessage())
    } catch (_: Exception) {
        TimetableProfileActionResult.Failed(failureMessage)
    }

    private fun addProfile(
        snap: TimetableSnapshot,
        profile: TimetableProfile,
        successMessage: String,
        copyFromId: String? = null,
    ): TimetableProfileActionResult = try {
        // 非当前档里的全局偏好只是旧镜像，复制时只保留它的档案级设置。
        val globals = repository.readRawSettings().filterKeys { it in GLOBAL_SETTINGS_KEYS }
        val local = copyFromId?.let { id ->
            repository.embeddedSettingsById()[id]?.filterKeys { it !in GLOBAL_SETTINGS_KEYS }
        }.orEmpty()
        repository.replaceAllProfilesAndSettings(
            profiles = snap.profiles + profile,
            activeProfileId = profile.id,
            settings = profile.settings,
            currentWeek = currentWeekFor(profile),
            preferredEmbeddedSettings = mapOf(profile.id to (local + globals)),
        )
        onProfileActivated?.invoke(profile.id)
        TimetableProfileActionResult.Success(successMessage)
    } catch (_: Exception) {
        TimetableProfileActionResult.Failed(TimetableStrings.saveFailed.text)
    }

    /**
     * 换档后的「当前周」：对齐 Dart `_applyProfileState`（`timetable_provider.dart:1139-1148`）。
     *
     * - 目标档**有开学日** ⇒ 按它自己的开学日把「今天」换算成日历周，再钳进学期周数
     *   （两份课表开学日不同时，切过去必须是目标档该在的那一周，而**不是**恢复上次浏览停留的周次）；
     * - 无开学日 ⇒ 无从推导，保留目标档持久化的 `currentWeek` 再钳（v2.0 行为）。
     */
    private fun currentWeekFor(profile: TimetableProfile): Int {
        val settings = profile.settings
        val week = WeekCalculator.calendarWeekForDate(
            date = clock(),
            semesterStart = settings.semesterStartDate,
            fallback = profile.currentWeek.toInt(),
        )
        return clampCurrentWeek(week, settings.semesterWeekCount)
    }

    /** Dart `clampCurrentWeekToSettings`（`lib/models/timetable_profile.dart:27-38`）。 */
    private fun clampCurrentWeek(week: Int, semesterWeekCount: Int): Int {
        val maxWeek = semesterWeekCount.coerceAtLeast(1)
        return week.coerceIn(1, maxWeek)
    }

    private fun buildItem(profile: TimetableProfile, snap: TimetableSnapshot): TimetableProfileItem {
        val settings = profile.settings
        val scheme = TimetableHostLogic.resolveActiveTimeScheme(snap.timeSchemes, settings.activeTimeSchemeId)
        return TimetableProfileItem(
            id = profile.id,
            name = profile.name,
            isActive = profile.id == snap.activeProfileId,
            isPartnerImported = profile.isPartnerImported,
            courseCount = profile.courses.size,
            timeSchemeId = settings.activeTimeSchemeId,
            currentWeek = profile.currentWeek,
            semesterStartDate = settings.semesterStartDate,
            firstSectionStartTime = (scheme?.sections ?: settings.sections).firstOrNull()?.startTime,
        )
    }

    /**
     * 本机是否还持有对方课表绑定（`partner_timetable_binding` 有值）。
     *
     * 读的是**同一份** `FlutterSharedPreferences`：`KeyValueStore` 的逻辑 key 不带
     * `flutter.` 前缀，情侣页写进去的键在这里按同一口径读得到。
     * 只判「有没有值」、不解码：键在、值坏也算「可能还绑定着」（坏值的留档自愈在
     * `CouplePartnerPortImpl.loadBinding` 那一层，这里不该顺手删别人的键）。
     */
    private fun hasPartnerBinding(): Boolean =
        !repository.rawStoredJson(PARTNER_BINDING_KEY).isNullOrBlank()

    /** 孤儿对方档：是对方课表档案，但本机已经没有绑定（S1 自愈的判据）。 */
    private fun isOrphanPartnerProfile(profile: TimetableProfile, partnerBound: Boolean): Boolean =
        profile.isPartnerImported && !partnerBound

    private companion object {
        /**
         * 绑定键（Dart `storage_service.dart:38` 的 `_partnerTimetableBindingKey`）。
         *
         * 与 `pages/sync/CoupleStores.kt` 的 `CouplePartnerStorage.BINDING_KEY` **必须同值**：
         * 本模块的 L0 classpath 不含 `pages/sync`，没法直接引那个常量，所以重复声明一份；
         * 一致性由 `CouplePartnerBindingKeyGuardTest` 逐字比对（改两边任一就红）。
         */
        const val PARTNER_BINDING_KEY: String = "partner_timetable_binding"

        /**
         * 整机级「全局偏好」键集 —— **唯一真源是 [AppGlobalSettingsStore.KEYS]**（Dart
         * `lib/services/app_global_settings_service.dart:59-114` 的 44 键）。
         *
         * 新建/复制档只按这份键集区分「跟课表走的档案级键」与「整机级键」：档案级键继承源档，
         * 全局键只认本机真源（见 [addProfile]）。
         *
         * 这里原本**手抄了第三份名单**。2026-11-11 对抗审查 H3：抄本一旦与正本漂移
         * （例如正本新增 `savedThemes` 而这里没加，或这里漏掉某键），该键就会被当成档案级键、
         * 按旧镜像写回真源；而当时的契约测试只钉了两个键，照样全绿——丢的是数据不是外观。
         * 现在只引用正本，别再复制一份。
         */
        val GLOBAL_SETTINGS_KEYS: Set<String> = AppGlobalSettingsStore.KEYS.toSet()

        /**
         * 纯 JVM 日志（`java.util.logging` 在 Android 上映射到 logcat）。
         *
         * 本类刻意不引 `android.util.Log`：`pages/timetable` 在 L0 里按纯 Kotlin 编译，
         * 一旦混入 Android 依赖，整个模块的轻量单测通道会被跳过。
         */
        val LOGGER: Logger = Logger.getLogger("TimetableProfilesController")
    }
}
