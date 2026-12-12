package dev.schoolwidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.LocalDateTime

class MainActivity : Activity() {

    private val dayFields = LinkedHashMap<Int, EditText>()
    private val dayChecks = LinkedHashMap<Int, CheckBox>()

    private lateinit var homeField: EditText
    private lateinit var schoolField: EditText
    private lateinit var prepField: EditText
    private lateinit var leadField: EditText
    private lateinit var transportGroup: RadioGroup
    private lateinit var transportList: LinearLayout
    private lateinit var nearbyList: LinearLayout
    private lateinit var planView: TextView
    private lateinit var transportLeadField: EditText
    private lateinit var statusView: TextView
    private lateinit var saveButton: Button

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Lang.localized(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Defaults.seed(this)
        setContentView(buildUi())
        Notify.ensureChannel(this)
        fillFromPrefs()
        refreshStatus()
        rebuildTransportList()
    }

    override fun onResume() {
        super.onResume()
        if (!::statusView.isInitialized) return
        refreshStatus()
        refreshPlan()
        if (Locator.hasPermission(this) && nearbyList.childCount == 0) findNearby()
    }

    // ---------------------------------------------------------------- UI

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun glass(fill: Int = 0x14FFFFFF, stroke: Int = 0x33FFFFFF, radius: Int = 16): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF07080B.toInt()) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(48))
        }
        scroll.addView(root)

        scroll.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                top = bars.top
                bottom = bars.bottom
            } else {
                top = insets.systemWindowInsetTop
                bottom = insets.systemWindowInsetBottom
            }
            root.setPadding(dp(20), dp(28) + top, dp(20), dp(48) + bottom)
            insets
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.settings_title)
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.01f
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.settings_subtitle)
            textSize = 12f
            setTextColor(0xFF8A8A8E.toInt())
            setPadding(0, dp(2), 0, dp(14))
        })

        statusView = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFE8E8EC.toInt())
            setBackground(glass())
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        root.addView(statusView)

        root.addView(section(R.string.section_language))
        val langGroup = RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        val langs = listOf(
            "uk" to R.string.lang_ua,
            "ru" to R.string.lang_ru,
            Lang.SYSTEM to R.string.lang_system
        )
        val currentLang = Lang.code(this)
        for ((code, labelRes) in langs) {
            val button = RadioButton(this).apply {
                text = getString(labelRes)
                tag = code
                textSize = 13f
                setTextColor(Color.WHITE)
                id = View.generateViewId()
                isChecked = code == currentLang
                setPadding(0, dp(2), dp(10), dp(2))
            }
            langGroup.addView(button)
        }
        langGroup.setOnCheckedChangeListener { group, checkedId ->
            val code = group.findViewById<RadioButton>(checkedId)?.tag as? String ?: return@setOnCheckedChangeListener
            if (code == Lang.code(this)) return@setOnCheckedChangeListener
            Lang.set(this, code)
            WidgetUi.refreshAll(this)
            recreate()
        }
        root.addView(langGroup)

        root.addView(section(R.string.section_transport))
        root.addView(hint(getString(R.string.transport_note)))
        transportList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(transportList, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        val transportButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        transportButtons.addView(wrap(secondaryButton(getString(R.string.transport_add_route)) { addRoute() }, 1f, dp(6)))
        transportButtons.addView(wrap(secondaryButton(getString(R.string.transport_add_bus)) { addIntervalRoute() }, 1f, 0))
        root.addView(transportButtons)

        root.addView(Button(this).apply {
            text = getString(R.string.transport_nearby)
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackground(glass(0xFFE5484D.toInt(), 0xFFE5484D.toInt(), 16))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener { findNearby() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        root.addView(hint(getString(R.string.location_note)))

        nearbyList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(nearbyList, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })

        root.addView(section(R.string.plan_title))
        planView = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFE8E8EC.toInt())
            setBackground(glass())
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setLineSpacing(dp(3).toFloat(), 1f)
            text = getString(R.string.plan_none)
        }
        root.addView(planView)

        root.addView(section(R.string.section_addresses))
        homeField = field(getString(R.string.hint_home), "місто, вулиця, будинок")
        root.addView(homeField)
        schoolField = field(getString(R.string.hint_school), "місто, школа, адреса")
        root.addView(schoolField)
        root.addView(hint(getString(R.string.addresses_note)))

        root.addView(section(R.string.section_transport_mode))
        transportGroup = RadioGroup(this).apply { orientation = LinearLayout.VERTICAL }
        val modes = listOf(
            "walk" to R.string.mode_walk,
            "bike" to R.string.mode_bike,
            "car" to R.string.mode_car,
            "transit" to R.string.mode_transit
        )
        for ((key, labelRes) in modes) {
            val button = RadioButton(this).apply {
                text = getString(labelRes)
                tag = key
                textSize = 15f
                setTextColor(Color.WHITE)
                id = View.generateViewId()
                setPadding(0, dp(3), 0, dp(3))
            }
            transportGroup.addView(button)
        }
        root.addView(transportGroup)

        root.addView(section(R.string.section_time))
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }
        prepField = numberField(getString(R.string.time_prep), "5")
        leadField = numberField(getString(R.string.time_lead), "10")
        timeRow.addView(wrap(prepField, 1f, dp(8)))
        timeRow.addView(wrap(leadField, 1f, 0))
        root.addView(timeRow)

        transportLeadField = numberField(getString(R.string.transport_lead), "15")
        root.addView(transportLeadField, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        root.addView(section(R.string.section_schedule))
        root.addView(hint(getString(R.string.schedule_note)))

        for (day in 1..7) {
            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(10), 0, dp(2))
            }
            val check = CheckBox(this).apply {
                text = S.dayFull(this@MainActivity, day)
                textSize = 15f
                setTextColor(Color.WHITE)
                setPadding(0, 0, 0, 0)
            }
            val edit = EditText(this).apply {
                textSize = 13f
                setTextColor(Color.WHITE)
                setHintTextColor(0xFF6E6E73.toInt())
                hint = "08:30-09:15\n09:25-10:10"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                setBackground(glass(0x12FFFFFF, 0x2BFFFFFF, 12))
                setPadding(dp(12), dp(10), dp(12), dp(10))
                minLines = 2
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
            }
            check.setOnCheckedChangeListener { _, checked ->
                edit.isEnabled = checked
                edit.alpha = if (checked) 1f else 0.45f
            }
            block.addView(check)
            block.addView(edit, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) })
            dayChecks[day] = check
            dayFields[day] = edit
            root.addView(block)
        }

        saveButton = Button(this).apply {
            text = getString(R.string.save)
            textSize = 15f
            setTextColor(Color.BLACK)
            setBackground(glass(0xFFF2F2F7.toInt(), 0xFFF2F2F7.toInt(), 16))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { saveAll() }
        }
        root.addView(saveButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(24) })

        root.addView(secondaryButton(getString(R.string.test_notification)) { testNotification() },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) })

        root.addView(secondaryButton(getString(R.string.allow_notifications)) { askNotifications() },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) })

        root.addView(TextView(this).apply {
            text = getString(R.string.hint_widget)
            textSize = 11f
            setTextColor(0xFF6E6E73.toInt())
            setPadding(0, dp(24), 0, 0)
            setLineSpacing(dp(2).toFloat(), 1f)
        })

        return scroll
    }

    private fun section(res: Int): TextView = TextView(this).apply {
        text = getString(res).uppercase()
        textSize = 11f
        letterSpacing = 0.12f
        setTextColor(0xFF8A8A8E.toInt())
        setPadding(0, dp(22), 0, dp(6))
    }

    private fun hint(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 11f
        setTextColor(0xFF6E6E73.toInt())
        setPadding(0, dp(6), 0, 0)
        setLineSpacing(dp(1).toFloat(), 1f)
    }

    private fun field(hintText: String, placeholder: String): EditText = EditText(this).apply {
        hint = placeholder
        contentDescription = hintText
        textSize = 15f
        setTextColor(Color.WHITE)
        setHintTextColor(0xFF6E6E73.toInt())
        inputType = InputType.TYPE_CLASS_TEXT
        setBackground(glass(0x12FFFFFF, 0x2BFFFFFF, 12))
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setSingleLine()
        setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) WidgetUi.refreshAll(this@MainActivity)
        }
    }

    private fun numberField(hintText: String, placeholder: String): EditText = EditText(this).apply {
        hint = placeholder
        contentDescription = hintText
        textSize = 15f
        setTextColor(Color.WHITE)
        setHintTextColor(0xFF6E6E73.toInt())
        inputType = InputType.TYPE_CLASS_NUMBER
        setBackground(glass(0x12FFFFFF, 0x2BFFFFFF, 12))
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setSingleLine()
    }

    private fun secondaryButton(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(Color.WHITE)
        setBackground(glass(0x14FFFFFF, 0x33FFFFFF, 16))
        setPadding(dp(16), dp(12), dp(16), dp(12))
        setOnClickListener { onClick() }
    }

    private fun wrap(view: View, weight: Float, endMargin: Int): LinearLayout {
        val container = LinearLayout(this)
        container.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        container.addView(view, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        container.setPadding(0, 0, endMargin, 0)
        return container
    }

    // ----------------------------------------------------------- transport

    private fun rebuildTransportList() {
        if (!::transportList.isInitialized) return
        transportList.removeAllViews()
        val picks = TransportRepo.picks(this)
        if (picks.isEmpty()) {
            transportList.addView(TextView(this).apply {
                text = getString(R.string.transport_empty)
                textSize = 13f
                setTextColor(0xFF8A8A8E.toInt())
                setPadding(0, dp(2), 0, dp(2))
            })
            return
        }
        picks.forEach { pick ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setBackground(glass(0x10FFFFFF, 0x2AFFFFFF, 14))
                setPadding(dp(14), dp(10), dp(8), dp(10))
            }
            val title = if (pick.routeId.isEmpty()) {
                getString(if (pick.kind == "bus") R.string.tr_bus else R.string.tr_trolley) + " " + pick.short
            } else {
                TransportRepo.title(this, pick)
            }
            val subtitle = if (pick.routeId.isEmpty()) {
                getString(R.string.transport_dialog_around, pick.interval)
            } else {
                pick.stopName
            }
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(this).apply {
                text = title
                textSize = 14f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            })
            texts.addView(TextView(this).apply {
                text = subtitle
                textSize = 12f
                setTextColor(0xFFA0A0A8.toInt())
            })
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Button(this).apply {
                text = "\u00D7"
                textSize = 16f
                setTextColor(0xFFB0B0B8.toInt())
                background = null
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(12), 0, dp(12), 0)
                setOnClickListener {
                    TransportRepo.save(this@MainActivity, picks.filter { it !== pick })
                    rebuildTransportList()
                    WidgetUi.refreshAll(this@MainActivity)
                }
            })
            transportList.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
    }

    // ----------------------------------------------------------- location

    private fun findNearby() {
        if (!Locator.hasPermission(this)) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                44
            )
            return
        }
        statusView.text = getString(R.string.locating)
        Locator.request(this) { location ->
            runOnUiThread {
                refreshStatus()
                val fallback = Travel.storedHome(this)
                val lat = location?.latitude ?: fallback?.lat
                val lon = location?.longitude ?: fallback?.lon
                if (lat == null || lon == null) {
                    Toast.makeText(this, getString(R.string.location_none), Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                if (location == null) {
                    Toast.makeText(this, getString(R.string.location_fallback), Toast.LENGTH_SHORT).show()
                }
                renderNearby(lat, lon)
            }
        }
    }

    private fun renderNearby(lat: Double, lon: Double) {
        if (!::nearbyList.isInitialized) return
        val stops = TransportRepo.nearby(this, lat, lon, LocalDateTime.now())
        nearbyList.removeAllViews()
        if (stops.isEmpty()) {
            nearbyList.addView(TextView(this).apply {
                text = getString(R.string.transport_nearby_empty)
                textSize = 13f
                setTextColor(0xFF8A8A8E.toInt())
                setPadding(0, dp(4), 0, dp(4))
            })
            return
        }
        stops.forEach { stop ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackground(glass(0x10FFFFFF, 0x2AFFFFFF, 14))
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            row.addView(TextView(this).apply {
                text = stop.name + " \u00B7 " + getString(R.string.distance_m, stop.distanceM)
                textSize = 14f
                setTextColor(Color.WHITE)
                setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL))
            })
            val line = stop.options
                .distinctBy { it.short + "|" + it.terminal }
                .take(3)
                .joinToString("   ") { option ->
                    val title = TransportRepo.title(this, option.kind, option.short)
                    val direction = getString(R.string.transport_direction, option.terminal)
                    val minutes = option.minutes?.let { S.duration(this, it) } ?: getString(R.string.tr_none)
                    "$title $direction \u00B7 $minutes"
                }
            row.addView(TextView(this).apply {
                text = line
                textSize = 11.5f
                setTextColor(0xFFA0A0A8.toInt())
                setPadding(0, dp(2), 0, 0)
            })
            row.setOnClickListener { showStopOptions(stop) }
            nearbyList.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
    }

    private fun refreshPlan() {
        if (!::planView.isInitialized) return
        val home = Travel.storedHome(this)
        val school = Travel.storedSchool(this)
        if (home == null || school == null) {
            planView.text = getString(R.string.plan_none)
            return
        }
        val plans = TransportRepo.plan(
            this, home.lat, home.lon, school.lat, school.lon, LocalDateTime.now(), limit = 2
        )
        planView.text = if (plans.isEmpty()) {
            getString(R.string.plan_none)
        } else {
            plans.joinToString("\n") { plan ->
                getString(
                    R.string.plan_line,
                    TransportRepo.title(this, plan.kind, plan.short),
                    plan.boardStop + " \u2192 " + plan.alightStop,
                    Fmt.hhmm(plan.departMinute),
                    Fmt.hhmm(plan.arriveMinute),
                    Fmt.hhmm(plan.leaveHomeMinute)
                )
            }
        }
    }

    private fun showStopOptions(stop: NearbyStop) {
        val labels = stop.options.map { option ->
            val name = TransportRepo.title(this, option.kind, option.short)
            val minutes = option.minutes?.let { S.duration(this, it) } ?: getString(R.string.tr_none)
            val direction = getString(R.string.transport_direction, option.terminal)
            "$name $direction \u00B7 $minutes"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(stop.name)
            .setItems(labels) { _, which ->
                val option = stop.options[which]
                val picks = TransportRepo.picks(this).toMutableList()
                picks.add(
                    TrPick(
                        routeId = option.routeId,
                        short = option.short,
                        kind = option.kind,
                        leg = option.leg,
                        stop = option.stopIndex,
                        stopName = option.stopName,
                        interval = 0,
                        anchor = 0
                    )
                )
                TransportRepo.save(this, picks)
                rebuildTransportList()
                refreshPlan()
                WidgetUi.refreshAll(this)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun addRoute() {        if (TransportRepo.picks(this).size >= 2) {
            Toast.makeText(this, getString(R.string.transport_limit), Toast.LENGTH_SHORT).show()
            return
        }
        val routes = TransportRepo.catalog(this)
        if (routes.isEmpty()) return
        val labels = routes.map { "${it.short} \u00B7 ${it.name}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.transport_pick_route)
            .setItems(labels) { _, which -> pickStop(routes[which]) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickStop(route: TrRoute) {
        val legs = ArrayList<Triple<Int, Int, String>>()
        route.legs.forEachIndexed { legIndex, leg ->
            val legName = getString(
                if (legIndex == 0) R.string.transport_leg_forward else R.string.transport_leg_back
            )
            leg.stops.forEachIndexed { stopIndex, stop ->
                legs.add(Triple(legIndex, stopIndex, stop.name + " \u00B7 " + legName))
            }
        }
        val labels = legs.map { it.third }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.transport_pick_stop)
            .setItems(labels) { _, which ->
                val (legIndex, stopIndex, label) = legs[which]
                val pick = TrPick(
                    routeId = route.id,
                    short = route.short,
                    kind = route.kind,
                    leg = legIndex,
                    stop = stopIndex,
                    stopName = label.substringBefore(" \u00B7 "),
                    interval = 0,
                    anchor = 0
                )
                val picks = TransportRepo.picks(this).toMutableList()
                picks.add(pick)
                TransportRepo.save(this, picks)
                rebuildTransportList()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun addIntervalRoute() {
        if (TransportRepo.picks(this).size >= 2) {
            Toast.makeText(this, getString(R.string.transport_limit), Toast.LENGTH_SHORT).show()
            return
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val number = EditText(this).apply {
            hint = getString(R.string.transport_dialog_bus_number)
            inputType = InputType.TYPE_CLASS_TEXT
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF8A8A8E.toInt())
        }
        val interval = EditText(this).apply {
            hint = getString(R.string.transport_dialog_interval)
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF8A8A8E.toInt())
        }
        column.addView(number)
        column.addView(interval)

        AlertDialog.Builder(this)
            .setTitle(R.string.transport_add_bus)
            .setView(column)
            .setPositiveButton(R.string.add) { _, _ ->
                val short = number.text.toString().trim().ifBlank { "?" }
                val every = interval.text.toString().toIntOrNull()?.coerceIn(1, 240) ?: 10
                val pick = TrPick(
                    routeId = "",
                    short = short,
                    kind = "bus",
                    leg = 0,
                    stop = 0,
                    stopName = "",
                    interval = every,
                    anchor = 6 * 60
                )
                val picks = TransportRepo.picks(this).toMutableList()
                picks.add(pick)
                TransportRepo.save(this, picks)
                rebuildTransportList()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ------------------------------------------------------------- state

    private fun fillFromPrefs() {
        val prefs = Prefs.sp(this)
        homeField.setText(prefs.getString(Prefs.HOME_ADDRESS, ""))
        schoolField.setText(prefs.getString(Prefs.SCHOOL_ADDRESS, ""))
        prepField.setText(Prefs.prep(this).toString())
        leadField.setText(Prefs.lead(this).toString())
        transportLeadField.setText(Prefs.transportLead(this).toString())

        val mode = Prefs.transport(this)
        for (i in 0 until transportGroup.childCount) {
            val button = transportGroup.getChildAt(i) as? RadioButton ?: continue
            if (button.tag == mode) {
                button.isChecked = true
                break
            }
        }
        if (transportGroup.checkedRadioButtonId == -1) {
            (transportGroup.getChildAt(0) as? RadioButton)?.isChecked = true
        }

        val schedule = Schedule.load(this)
        for (day in 1..7) {
            val lessons = schedule[day] ?: emptyList()
            dayChecks[day]?.isChecked = lessons.isNotEmpty()
            dayFields[day]?.setText(Schedule.toText(lessons))
            dayFields[day]?.isEnabled = lessons.isNotEmpty()
            dayFields[day]?.alpha = if (lessons.isNotEmpty()) 1f else 0.45f
        }
    }

    private fun selectedTransport(): String {
        val id = transportGroup.checkedRadioButtonId
        if (id != -1) {
            val button = findViewById<RadioButton>(id)
            (button?.tag as? String)?.let { return it }
        }
        return "walk"
    }

    private fun refreshStatus() {
        if (!::statusView.isInitialized) return
        val travel = Prefs.sp(this).getInt(Prefs.TRAVEL_MINUTES, 0)
        val departure = Alarms.todayDeparture(this, LocalDate.now())
        val hasRoute = Travel.storedHome(this) != null && Travel.storedSchool(this) != null
        val pieces = ArrayList<String>()
        when {
            hasRoute && travel > 0 -> pieces.add(getString(R.string.route_line, travel))
            travel > 0 -> pieces.add(getString(R.string.route_default, travel))
            else -> pieces.add(getString(R.string.route_none))
        }
        if (departure != null) pieces.add(getString(R.string.exit_line, Fmt.hhmm(departure.departMinute)))
        pieces.add(getString(R.string.reminder_line, Prefs.lead(this)))
        statusView.text = pieces.joinToString(" \u00B7 ")
    }

    // -------------------------------------------------------------- save

    private fun saveAll() {
        val home = homeField.text.toString().trim()
        val school = schoolField.text.toString().trim()
        val prefs = Prefs.sp(this)

        val byDay = HashMap<Int, List<Lesson>>()
        for (day in 1..7) {
            val enabled = dayChecks[day]?.isChecked == true
            val raw = dayFields[day]?.text?.toString() ?: ""
            byDay[day] = if (enabled) Schedule.parseDay(raw) else emptyList()
        }
        Schedule.save(this, byDay)

        prefs.edit()
            .putString(Prefs.HOME_ADDRESS, home)
            .putString(Prefs.SCHOOL_ADDRESS, school)
            .putString(Prefs.TRANSPORT, selectedTransport())
            .putInt(Prefs.PREP_MINUTES, (prepField.text.toString().toIntOrNull() ?: 5).coerceIn(0, 120))
            .putInt(Prefs.LEAD_MINUTES, (leadField.text.toString().toIntOrNull() ?: 10).coerceIn(0, 180))
            .putInt(
                Prefs.TRANSPORT_LEAD,
                (transportLeadField.text.toString().toIntOrNull() ?: 15).coerceIn(1, 60)
            )
            .apply()

        saveButton.isEnabled = false
        statusView.text = getString(R.string.saving)

        Thread {
            val problems = ArrayList<String>()
            try {
                if (home.isNotEmpty()) {
                    val known = prefs.getString(Prefs.HOME_QUERY, null)
                    if (known != home || prefs.getString(Prefs.HOME_LAT, null) == null) {
                        val point = Travel.geocode(home)
                        if (point != null) {
                            prefs.edit()
                                .putString(Prefs.HOME_LAT, point.lat.toString())
                                .putString(Prefs.HOME_LON, point.lon.toString())
                                .putString(Prefs.HOME_QUERY, home)
                                .apply()
                        } else {
                            problems.add(getString(R.string.not_found_home))
                        }
                    }
                }
                if (school.isNotEmpty()) {
                    val known = prefs.getString(Prefs.SCHOOL_QUERY, null)
                    if (known != school || prefs.getString(Prefs.SCHOOL_LAT, null) == null) {
                        val point = Travel.geocode(school)
                        if (point != null) {
                            prefs.edit()
                                .putString(Prefs.SCHOOL_LAT, point.lat.toString())
                                .putString(Prefs.SCHOOL_LON, point.lon.toString())
                                .putString(Prefs.SCHOOL_QUERY, school)
                                .apply()
                        } else {
                            problems.add(getString(R.string.not_found_school))
                        }
                    }
                }

                val minutes = Background.recomputeRoute(this)
                Travel.fetchWeather(this)

                runOnUiThread {
                    saveButton.isEnabled = true
                    WidgetUi.refreshAll(this)
                    Alarms.rescheduleDeparture(this)
                    Background.refreshIfStale(this, force = true)
                    refreshStatus()
                    refreshPlan()
                    val tail = if (problems.isEmpty()) "" else " \u00B7 " + problems.joinToString(", ")
                    val head = if (minutes != null) getString(R.string.saved_route, minutes) else getString(R.string.saved)
                    Toast.makeText(this, head + tail, Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                runOnUiThread {
                    saveButton.isEnabled = true
                    statusView.text = getString(R.string.net_error, t.message ?: "")
                }
            }
        }.start()
    }

    private fun testNotification() {
        if (!Notify.canPost(this)) {
            askNotifications()
            return
        }
        val departure = Alarms.todayDeparture(this, LocalDate.now())
        if (departure == null) {
            Toast.makeText(this, getString(R.string.no_lessons_today), Toast.LENGTH_SHORT).show()
            return
        }
        Notify.departure(
            this,
            LocalDate.now().toString(),
            departure.departMinute,
            departure.travel,
            force = true
        )
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, getString(R.string.notifications_on), Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, getString(R.string.notifications_on), Toast.LENGTH_SHORT).show()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 33)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 33) {
            val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                this,
                getString(if (granted) R.string.notifications_granted else R.string.notifications_denied),
                Toast.LENGTH_SHORT
            ).show()
            if (granted) Alarms.rescheduleDeparture(this)
        }
        if (requestCode == 44) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                findNearby()
            } else {
                Toast.makeText(this, getString(R.string.location_fallback), Toast.LENGTH_SHORT).show()
                Travel.storedHome(this)?.let { renderNearby(it.lat, it.lon) }
            }
        }
    }
}
