package ru.btautoplay

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import ru.btautoplay.databinding.ActivityTargetAppPickerBinding

class TargetAppPickerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityTargetAppPickerBinding
    private lateinit var adapter: TargetAppsAdapter
    private var allApps: List<TargetAppItem> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        EventLog.init(this)
        binding = ActivityTargetAppPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyEdgeToEdgeInsets(binding.root)

        adapter = TargetAppsAdapter { item ->
            Prefs.targetPackage = item.packageName
            EventLog.add("Целевое приложение: ${item.label} (${item.packageName})")
            setResult(RESULT_OK, Intent().putExtra(EXTRA_PACKAGE, item.packageName))
            finish()
        }
        binding.appsList.layoutManager = LinearLayoutManager(this)
        binding.appsList.adapter = adapter

        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString().orEmpty())
            }
        })

        loadApps()
    }

    private fun loadApps() {
        val pm = packageManager
        val selected = Prefs.targetPackage
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(launchIntent, PackageManager.MATCH_ALL)

        allApps = resolved
            .mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                val pkg = appInfo.packageName
                if (pkg == packageName) return@mapNotNull null
                val label = try {
                    pm.getApplicationLabel(appInfo)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                } catch (_: Exception) {
                    pkg
                }
                TargetAppItem(
                    label = label,
                    packageName = pkg,
                    selected = pkg == selected
                )
            }
            .distinctBy { it.packageName }
            .sortedWith(
                compareByDescending<TargetAppItem> { it.selected }
                    .thenBy { it.label.lowercase() }
            )

        applyFilter(binding.searchInput.text?.toString().orEmpty())
        EventLog.add("Список приложений: ${allApps.size}")
    }

    private fun applyFilter(query: String) {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        adapter.submit(filtered)
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
    }
}
