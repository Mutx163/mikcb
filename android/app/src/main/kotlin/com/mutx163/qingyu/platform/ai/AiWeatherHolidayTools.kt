package com.mutx163.qingyu.platform.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.calendar.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.settings.HolidayEditorLogic
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.weather.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class AiWeatherHolidayTools(private val androidContext: Context, private val repository: TimetableRepository,
    private val host: AiHostActions, private val holidayLogs: () -> List<HolidayLogLine> = { emptyList() }) : AiToolProvider {
    private val prefs = PrefsKeyValueStore(androidContext)
    private val service = WeatherService(OkHttpWeatherHttp())
    private var lastHolidayLogs: List<HolidayLogLine> = emptyList()
    private val operations = SettingsOperations(repository)
    private var searchResults: List<WeatherLocation> = emptyList()

    override fun definitions(context: AiExecutionContext): List<AiToolDefinition> = listOf(
        settingsDefinition("weather_read", "Read weather city and fetch state", mutating = false),
        settingsDefinition("weather_search_city", "Search cities and return selection indexes", mapOf("query" to mapOf("type" to "string")), mutating = false),
        settingsDefinition("weather_select_city", "Choose a city from the most recent search; indexes start at zero", mapOf("index" to mapOf("type" to "integer"))),
        settingsDefinition("weather_locate", "Use current location or relocate, requesting location permission when needed", scope = AiCapabilityScope.INTERACTION),
        settingsDefinition("weather_retry", "Retry weather refresh and return the real fetch outcome"),
        settingsDefinition("weather_enabled", "Set weather enabled explicitly; locate if enabling without a selected city", mapOf("enabled" to mapOf("type" to "boolean"))),
        settingsDefinition("weather_display", "Set day, week, detail, phenomenon, temperature or precipitation display", mapOf(
            "field" to mapOf("type" to "string", "enum" to listOf("day", "week", "sheet", "phenomenon", "temperature", "probability")),
            "enabled" to mapOf("type" to "boolean")), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
        settingsDefinition("holiday_read", "Read statutory holidays, custom holidays and update logs", mutating = false),
        settingsDefinition("holiday_refresh", "Check and update statutory holiday data, returning the actual update outcome"),
        settingsDefinition("holiday_marking", "Set holiday marking explicitly for the current timetable", mapOf("enabled" to mapOf("type" to "boolean")), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
        settingsDefinition("holiday_edit_custom", "Add, update or delete a custom holiday group, preserving dates and vacation/workday type", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("add", "update", "delete")),
            "groupId" to mapOf("type" to "string"), "name" to mapOf("type" to "string"),
            "start" to mapOf("type" to "string"), "end" to mapOf("type" to "string"),
            "type" to mapOf("type" to "string", "enum" to listOf("vacation", "adjusted_workday"))), listOf("action")),
    )

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        return try {
            val arguments = context.settingsArguments(argumentsJson)
            context.checkpoint()?.let { return it }
            val job = currentCoroutineContext()
            val beforeWrite = {
                job.ensureActive()
                context.authorize?.invoke()?.let { throw SettingsAuthorizationFailure(it) }
                Unit
            }
            val weatherPrefs = WeatherPreferences(prefs, beforeWrite)
            val locationSource = AndroidWeatherLocationSource(androidContext,
                reverseGeocode = { lat, lon -> service.reverseGeocode(lat, lon) }, networkGeocode = { service.networkGeocode() })
            val weather = WeatherProvider(service, weatherPrefs, locationSource).apply { loadCached() }
            val holidays = HolidayProvider(HolidayService(OkHttpHolidayHttp()), HolidayPreferences(prefs, beforeWrite),
                builtinJson = { year -> runCatching { androidContext.assets.open("holidays/$year.json").bufferedReader().use { it.readText() } }.getOrNull() })
            if (name == "weather_search_city") {
                searchResults = requireNotNull(weather.searchLocations(arguments.text("query"))) { "city_search_failed" }
                return AiOperationResult.Completed(MiniJson.encode(searchResults.mapIndexed { index, city -> mapOf(
                    "index" to index, "name" to city.displayName, "region" to city.regionLabel) }))
            }
            if (name == "weather_read") return AiOperationResult.Completed(MiniJson.encode(mapOf(
                "enabled" to weatherPrefs.isEnabled(), "city" to weatherPrefs.loadLocation()?.toJson(),
                "state" to weather.state.name, "forecast" to weatherPrefs.loadForecast()?.toJson())))
            if (name == "weather_locate") return locate(context, weather, weatherPrefs, locationSource)
            if (name == "weather_enabled") {
                val enabled = arguments["enabled"] as? Boolean ?: error("boolean_required")
                if (enabled && weather.location == null) {
                    val located = locate(context, weather, weatherPrefs, locationSource)
                    if (located !is AiOperationResult.Completed) return located
                }
                val saved = context.commit {
                    weatherPrefs.setEnabled(enabled)
                    check(weatherPrefs.isEnabled() == enabled) { "weather_save_failed" }
                    repository.notifyStateChanged()
                    AiOperationResult.Completed(MiniJson.encode(mapOf("enabled" to enabled, "forecastUpdated" to false)))
                }
                if (saved !is AiOperationResult.Completed) return saved
                weather.reloadCached()
                weather.ensureFresh()
                return context.commit {
                    repository.notifyStateChanged()
                    AiOperationResult.Completed(MiniJson.encode(mapOf("enabled" to enabled, "city" to weather.location?.toJson(),
                        "forecastReady" to (weather.state == WeatherState.READY), "forecastFailure" to weather.lastFetchFailure?.name)))
                }
            }
            if (name == "weather_select_city") {
                val number = arguments["index"] as? Number ?: error("index_required")
                require(number.toDouble() == number.toInt().toDouble()) { "integer_required:index" }
                val city = requireNotNull(searchResults.getOrNull(number.toInt())) { "search_again" }
                return selectCity(city, null, weather, weatherPrefs, context)
            }
            if (name == "weather_retry") {
                require(weather.location != null) { "city_required" }
                weather.retry()
                context.checkpoint()?.let { return it }
                check(weather.state == WeatherState.READY) { "weather_fetch_failed:" + weather.lastFetchFailure }
                return context.commit {
                    repository.notifyStateChanged()
                    AiOperationResult.Completed("Weather updated")
                }
            }
            if (name == "weather_display") {
                require(weatherPrefs.isEnabled()) { "weather_disabled" }
                val enabled = arguments["enabled"] as? Boolean ?: error("boolean_required")
                return context.commit {
                operations.update(context.profileId) { model ->
                    when (arguments.text("field")) {
                        "day" -> model.copy(weatherShowOnDayCard = enabled)
                        "week" -> model.copy(weatherShowOnWeekCard = enabled)
                        "sheet" -> model.copy(weatherShowOnSheet = enabled)
                        "phenomenon" -> model.copy(weatherShowPhenomenon = enabled)
                        "temperature" -> model.copy(weatherShowTemperature = enabled)
                        "probability" -> model.copy(weatherShowProbability = enabled)
                        else -> error("unknown_weather_field")
                    }
                }
                AiOperationResult.Completed("Weather display settings saved")
                }
            }
            if (name == "holiday_marking") {
                val enabled = arguments["enabled"] as? Boolean ?: error("boolean_required")
                return context.commit {
                operations.update(context.profileId) { it.copy(enableHolidayMarking = enabled) }
                refreshSettingsRuntime(androidContext, repository)
                AiOperationResult.Completed("Holiday marking saved")
                }
            }
            holidays.reloadCached()
            if (name == "holiday_read") return AiOperationResult.Completed(MiniJson.encode(mapOf(
                "entries" to holidays.mergedData()?.entries?.map { it.toJson() },
                "custom" to holidays.customHolidaysOrNull()?.map { it.toJson() },
                "logs" to (holidayLogs() + lastHolidayLogs).distinct().sortedByDescending { it.time }
                    .map { mapOf("time" to it.time, "message" to it.message) })))
            if (name == "holiday_refresh") {
                holidays.refresh()
                lastHolidayLogs = holidays.logs
                context.checkpoint()?.let { return it }
                check(holidays.snapshot.remoteFetchSucceeded == true) { "holiday_refresh_failed" }
                return context.commit {
                    repository.notifyStateChanged()
                    refreshSettingsRuntime(androidContext, repository)
                    AiOperationResult.Completed("Statutory holidays updated")
                }
            }
            require(name == "holiday_edit_custom") { "unknown_weather_holiday_tool" }
            val action = arguments.text("action")
            val groupId = if (action == "add") "ai-${UUID.randomUUID()}" else arguments.text("groupId")
            if (action == "delete") {
                val entries = holidays.customHolidaysOrNull()?.filter { it.groupId == groupId }.orEmpty()
                require(entries.isNotEmpty()) { "holiday_not_found" }
                val confirmation = settingsInteraction(host, context, AiUserActionKind.CONFIRM, "ai-settings-confirm",
                    com.mutx163.qingyu.pages.settings.SettingsStrings.confirmDeleteTitle.text, mapOf("groupId" to groupId,
                        "detail" to entries.joinToString("\n") { it.name + " · " + it.date.toLocalDate() }))
                if (confirmation !is AiOperationResult.Completed) return confirmation
                require(holidays.customHolidaysOrNull()?.any { it.groupId == groupId } == true) { "holiday_not_found" }
                return context.commit {
                    holidays.removeCustomHoliday(groupId)
                    repository.notifyStateChanged()
                    refreshSettingsRuntime(androidContext, repository)
                    AiOperationResult.Completed(MiniJson.encode(mapOf("groupId" to groupId, "saved" to true)))
                }
            }
            if (action != "delete") {
                require(action == "add" || action == "update") { "invalid_holiday_action" }
                val start = LocalDate.parse(arguments.text("start"))
                val end = LocalDate.parse(arguments.text("end"))
                val range = HolidayEditorLogic.pickerRange(context.date)
                require(!start.isBefore(range.first) && !end.isAfter(range.last) && !end.isBefore(start)) { "invalid_holiday_dates" }
                val type = arguments.text("type")
                require(type == "vacation" || type == "adjusted_workday") { "invalid_holiday_type" }
                val entries = HolidayEditorLogic.expandEntries(start, end, arguments.text("name").trim(), HolidayType.fromValue(type), groupId)
                return context.commit {
                    if (action == "add") holidays.addCustomHolidays(entries)
                    if (action == "update") {
                        require(holidays.customHolidaysOrNull()?.any { it.groupId == groupId } == true) { "holiday_not_found" }
                        holidays.updateCustomHoliday(groupId, entries)
                    }
                    repository.notifyStateChanged()
                    refreshSettingsRuntime(androidContext, repository)
                    AiOperationResult.Completed(MiniJson.encode(mapOf("groupId" to groupId, "saved" to true)))
                }
            }
            error("invalid_holiday_action")
        } catch (error: Exception) {
            if (error is SettingsAuthorizationFailure) return error.result
            if (error is java.util.concurrent.CancellationException) throw error
            AiOperationResult.Failed("weather_holiday_failed", error.message ?: "weather_holiday_failed")
        }
    }

    private suspend fun locate(context: AiExecutionContext, weather: WeatherProvider, preferences: WeatherPreferences,
        source: DeviceLocationSource): AiOperationResult {
        val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
            androidContext.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (!granted) {
            val result = settingsInteraction(host, context, AiUserActionKind.REQUEST_PERMISSION, "ai-settings-permission",
                com.mutx163.qingyu.pages.settings.SettingsStringsExt3.weatherSettingsTitle.text, mapOf("permissions" to listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), "grantMode" to "any"))
            if (result !is AiOperationResult.Completed) return result
        }
        val outcome = source.locate()
        context.checkpoint()?.let { return it }
        val city = requireNotNull(outcome.location) { "location_failed:" + outcome.failure }
        return selectCity(city, outcome.estimated, weather, preferences, context)
    }

    private suspend fun selectCity(city: WeatherLocation, estimated: Boolean?, weather: WeatherProvider,
        preferences: WeatherPreferences, context: AiExecutionContext): AiOperationResult {
        val selected = city.coarsened()
        val saved = context.commit {
            if (preferences.loadLocation()?.isSamePlaceAs(selected) != true) preferences.clearForecast()
            preferences.saveLocation(selected)
            check(preferences.loadLocation()?.isSamePlaceAs(selected) == true) { "city_save_failed" }
            repository.notifyStateChanged()
            AiOperationResult.Completed(MiniJson.encode(mapOf("city" to selected.toJson(), "estimated" to estimated, "forecastUpdated" to false)))
        }
        if (saved !is AiOperationResult.Completed) return saved
        weather.reloadCached()
        weather.ensureFresh()
        return context.commit {
            repository.notifyStateChanged()
            AiOperationResult.Completed(MiniJson.encode(mapOf("city" to selected.toJson(), "estimated" to estimated,
                "forecastReady" to (weather.state == WeatherState.READY), "forecastFailure" to weather.lastFetchFailure?.name)))
        }
    }
}

private class SettingsAuthorizationFailure(val result: AiOperationResult.Failed) : RuntimeException(result.toString())
