package eu.darken.sdmse.appcleaner.core.automation.specs

import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.common.screen.ipc.NodeSnapshot
import testhelpers.TestACSNodeInfo

/**
 * Chrome's storage page in Settings, Android 17, as the ADB helper's UiAutomation dumped it.
 *
 * DATA_SENSITIVE marks the nodes (the Clear storage / Clear cache row) that SD Maid's accessibility service
 * doesn't get. [shellSnapshot] keeps them, [acsTree] drops them. The dumps print neither the package nor
 * the enabled state: every node is enabled and belongs to com.android.settings.
 */
object SettingsStorageDumps {

    val PIXEL_8 = """
        FrameLayout id=null text='' desc='' [0,0][1080,2400]
          LinearLayout id=null text='' desc='' [0,0][1080,2400]
            FrameLayout id=android:id/content text='' desc='' [0,0][1080,2400]
              ScrollView id=com.android.settings:id/content_parent text='' desc='' [0,132][1080,2337]
                LinearLayout id=com.android.settings:id/app_bar text='' desc='' [0,132][1080,279]
                  FrameLayout id=com.android.settings:id/collapsing_toolbar text='' desc='Storage' [0,132][1080,279]
                    ViewGroup id=com.android.settings:id/action_bar text='' desc='' [21,132][1080,279]
                      ImageButton id=null text='' desc='Navigate up' [42,132][189,279] CLICKABLE focusable
                      View id=null text='' desc='' [210,132][1059,279]
                      TextView id=null text='Storage' desc='' [210,170][210,241]
                      LinearLayout id=null text='' desc='' [1080,132][1080,279]
                FrameLayout id=com.android.settings:id/content_frame text='' desc='' [0,279][1080,2337]
                  LinearLayout id=null text='' desc='' [0,279][1080,2337]
                    FrameLayout id=com.android.settings:id/main_content text='' desc='' [0,279][1080,2337]
                      LinearLayout id=com.android.settings:id/container_material text='' desc='' [0,279][1080,2337]
                        FrameLayout id=android:id/list_container text='' desc='' [0,279][1080,2337]
                          RecyclerView id=com.android.settings:id/recycler_view text='' desc='' [0,279][1080,2337]
                            FrameLayout id=null text='' desc='' [0,279][1080,731]
                              RelativeLayout id=com.android.settings:id/entity_header text='' desc='' [42,279][1038,731]
                                LinearLayout id=com.android.settings:id/entity_header_content text='' desc='' [84,342][996,689] CLICKABLE focusable
                                  ImageView id=com.android.settings:id/entity_header_icon text='' desc='' [445,342][634,531]
                                  TextView id=com.android.settings:id/entity_header_title text='Chrome' desc='' [441,552][639,629]
                                  TextView id=com.android.settings:id/entity_header_summary text='158.0.8127.42' desc='' [429,634][650,689]
                                LinearLayout id=null text='' desc='' [996,505][996,505]
                            LinearLayout id=null text='' desc='' [21,757][1059,973] DATA_SENSITIVE
                              LinearLayout id=com.android.settings:id/action1 text='' desc='' [63,757][540,973] CLICKABLE DATA_SENSITIVE
                                Button id=com.android.settings:id/button1 text='' desc='Clear storage' [207,757][396,904] CLICKABLE DATA_SENSITIVE focusable
                                TextView id=com.android.settings:id/text1 text='Clear storage' desc='' [63,920][540,973] DATA_SENSITIVE
                              LinearLayout id=com.android.settings:id/action2 text='' desc='' [540,757][1017,973] CLICKABLE DATA_SENSITIVE
                                Button id=com.android.settings:id/button2 text='' desc='Clear cache' [684,757][873,904] CLICKABLE DATA_SENSITIVE focusable
                                TextView id=com.android.settings:id/text2 text='Clear cache' desc='' [540,920][1017,973] DATA_SENSITIVE
                            LinearLayout id=null text='' desc='' [0,999][1080,1138]
                              RelativeLayout id=null text='' desc='' [42,1041][1038,1138]
                                TextView id=android:id/title text='Space used' desc='' [63,1062][1038,1117]
                            LinearLayout id=null text='' desc='' [0,1143][1080,1333]
                              LinearLayout id=null text='' desc='' [84,1143][996,1333]
                                RelativeLayout id=null text='' desc='' [84,1143][996,1333]
                                  TextView id=android:id/title text='App size' desc='' [84,1185][255,1241]
                                  TextView id=android:id/summary text='253 MB' desc='' [84,1241][214,1291]
                            LinearLayout id=null text='' desc='' [0,1338][1080,1528]
                              LinearLayout id=null text='' desc='' [84,1338][996,1528]
                                RelativeLayout id=null text='' desc='' [84,1338][996,1528]
                                  TextView id=android:id/title text='User data' desc='' [84,1380][277,1436]
                                  TextView id=android:id/summary text='33,07 MB' desc='' [84,1436][246,1486]
                            LinearLayout id=null text='' desc='' [0,1533][1080,1723]
                              LinearLayout id=null text='' desc='' [84,1533][996,1723]
                                RelativeLayout id=null text='' desc='' [84,1533][996,1723]
                                  TextView id=android:id/title text='Cache' desc='' [84,1575][212,1631]
                                  TextView id=android:id/summary text='163 MB' desc='' [84,1631][208,1681]
                            LinearLayout id=null text='' desc='' [0,1728][1080,1918]
                              LinearLayout id=null text='' desc='' [84,1728][996,1918]
                                RelativeLayout id=null text='' desc='' [84,1728][996,1918]
                                  TextView id=android:id/title text='Total' desc='' [84,1770][181,1826]
                                  TextView id=android:id/summary text='449 MB' desc='' [84,1826][216,1876]
                            LinearLayout id=null text='' desc='' [0,1955][1080,1955] CLICKABLE focusable
                            FrameLayout id=null text='' desc='' [0,1960][1080,2002]
                              LinearLayout id=null text='' desc='' [42,1960][1038,2002]
    """.trimIndent()

    val MOTOROLA_EDGE_70 = """
        FrameLayout id=null text='' desc='' [0,0][1220,2712]
          LinearLayout id=null text='' desc='' [0,0][1220,2712]
            FrameLayout id=android:id/content text='' desc='' [0,0][1220,2712]
              ScrollView id=com.android.settings:id/content_parent text='' desc='' [0,136][1220,2568]
                LinearLayout id=com.android.settings:id/app_bar text='' desc='' [0,136][1220,304]
                  FrameLayout id=com.android.settings:id/collapsing_toolbar text='' desc='Storage' [0,136][1220,304]
                    ViewGroup id=com.android.settings:id/action_bar text='' desc='' [0,136][1220,304]
                      ImageButton id=null text='' desc='Navigate up' [0,136][168,304] CLICKABLE focusable
                      View id=null text='' desc='' [216,136][1076,304]
                      TextView id=null text='Storage' desc='' [216,180][216,260]
                      LinearLayout id=null text='' desc='' [1076,136][1220,304]
                        Button id=null text='' desc='Search settings' [1076,148][1220,292] CLICKABLE focusable
                FrameLayout id=com.android.settings:id/content_frame text='' desc='' [0,304][1220,2568]
                  LinearLayout id=null text='' desc='' [0,304][1220,2568]
                    FrameLayout id=com.android.settings:id/main_content text='' desc='' [0,304][1220,2568]
                      LinearLayout id=com.android.settings:id/container_material text='' desc='' [0,304][1220,2568]
                        FrameLayout id=android:id/list_container text='' desc='' [0,304][1220,2568]
                          RecyclerView id=com.android.settings:id/recycler_view text='' desc='' [0,304][1220,2568]
                            FrameLayout id=null text='' desc='' [0,304][1220,807]
                              RelativeLayout id=com.android.settings:id/entity_header text='' desc='' [48,304][1172,807]
                                LinearLayout id=com.android.settings:id/entity_header_content text='' desc='' [96,376][1124,759] CLICKABLE focusable
                                  ImageView id=com.android.settings:id/entity_header_icon text='' desc='' [502,376][718,592]
                                  TextView id=com.android.settings:id/entity_header_title text='Chrome' desc='' [499,616][721,696]
                                  TextView id=com.android.settings:id/entity_header_summary text='158.0.8127.42' desc='' [481,702][738,759]
                                LinearLayout id=null text='' desc='' [1124,555][1124,555]
                            LinearLayout id=null text='' desc='' [24,837][1196,1083] DATA_SENSITIVE
                              LinearLayout id=com.android.settings:id/action1 text='' desc='' [72,837][610,1083] CLICKABLE DATA_SENSITIVE
                                Button id=com.android.settings:id/button1 text='' desc='Clear storage' [233,837][449,1005] CLICKABLE DATA_SENSITIVE focusable
                                TextView id=com.android.settings:id/text1 text='Clear storage' desc='' [72,1023][610,1083] DATA_SENSITIVE
                              LinearLayout id=com.android.settings:id/action2 text='' desc='' [610,837][1148,1083] CLICKABLE DATA_SENSITIVE
                                Button id=com.android.settings:id/button2 text='' desc='Clear cache' [771,837][987,1005] CLICKABLE DATA_SENSITIVE focusable
                                TextView id=com.android.settings:id/text2 text='Clear cache' desc='' [610,1023][1148,1083] DATA_SENSITIVE
                            LinearLayout id=null text='' desc='' [0,1113][1220,1267]
                              RelativeLayout id=null text='' desc='' [48,1161][1172,1267]
                                TextView id=android:id/title text='Space used' desc='' [72,1185][1172,1243]
                            LinearLayout id=null text='' desc='' [0,1273][1220,1491]
                              LinearLayout id=null text='' desc='' [96,1273][1124,1491]
                                RelativeLayout id=null text='' desc='' [96,1273][1124,1491]
                                  TextView id=android:id/title text='App size' desc='' [96,1321][295,1386]
                                  TextView id=android:id/summary text='272 MB' desc='' [96,1386][237,1443]
                            LinearLayout id=null text='' desc='' [0,1497][1220,1715]
                              LinearLayout id=null text='' desc='' [96,1497][1124,1715]
                                RelativeLayout id=null text='' desc='' [96,1497][1124,1715]
                                  TextView id=android:id/title text='User data' desc='' [96,1545][321,1610]
                                  TextView id=android:id/summary text='17.88 MB' desc='' [96,1610][263,1667]
                            LinearLayout id=null text='' desc='' [0,1721][1220,1939]
                              LinearLayout id=null text='' desc='' [96,1721][1124,1939]
                                RelativeLayout id=null text='' desc='' [96,1721][1124,1939]
                                  TextView id=android:id/title text='Cache' desc='' [96,1769][240,1834]
                                  TextView id=android:id/summary text='33.06 MB' desc='' [96,1834][280,1891]
                            LinearLayout id=null text='' desc='' [0,1945][1220,2163]
                              LinearLayout id=null text='' desc='' [96,1945][1124,2163]
                                RelativeLayout id=null text='' desc='' [96,1945][1124,2163]
                                  TextView id=android:id/title text='Total' desc='' [96,1993][207,2058]
                                  TextView id=android:id/summary text='323 MB' desc='' [96,2058][240,2115]
                            LinearLayout id=null text='' desc='' [0,2205][1220,2205] CLICKABLE focusable
                            FrameLayout id=null text='' desc='' [0,2211][1220,2259]
                              LinearLayout id=null text='' desc='' [48,2211][1172,2259]
          View id=android:id/navigationBarBackground text='' desc='' [0,2568][1220,2712]
    """.trimIndent()

    const val SETTINGS_PKG = "com.android.settings"

    private class DumpNode(
        val className: String,
        val viewId: String?,
        val text: String?,
        val contentDescription: String?,
        val bounds: ACSNodeInfo.ScreenBounds,
        val isClickable: Boolean,
        val isDataSensitive: Boolean,
        val children: MutableList<DumpNode> = mutableListOf(),
    )

    private val LINE = Regex("""^( *)(\S+) id=(\S+) text='(.*)' desc='(.*)' \[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)](.*)$""")

    private fun qualify(simpleName: String): String = when (simpleName) {
        "View", "ViewGroup" -> "android.view.$simpleName"
        "RecyclerView" -> "androidx.recyclerview.widget.RecyclerView"
        else -> "android.widget.$simpleName"
    }

    private fun parse(dump: String): DumpNode {
        val stack = mutableListOf<Pair<Int, DumpNode>>()
        var root: DumpNode? = null
        for (line in dump.lines().filter { it.isNotBlank() }) {
            val match = requireNotNull(LINE.matchEntire(line)) { "Unparseable dump line: $line" }
            val g = match.groupValues
            val depth = g[1].length / 2
            val flags = g[10].trim().split(" ").toSet()
            val node = DumpNode(
                className = qualify(g[2]),
                viewId = g[3].takeUnless { it == "null" },
                text = g[4].ifEmpty { null },
                contentDescription = g[5].ifEmpty { null },
                bounds = ACSNodeInfo.ScreenBounds(g[6].toInt(), g[7].toInt(), g[8].toInt(), g[9].toInt()),
                isClickable = "CLICKABLE" in flags,
                isDataSensitive = "DATA_SENSITIVE" in flags,
            )
            while (stack.isNotEmpty() && stack.last().first >= depth) stack.removeAt(stack.lastIndex)
            if (stack.isEmpty()) {
                require(root == null) { "Second root in dump: $line" }
                root = node
            } else {
                stack.last().second.children += node
            }
            stack += depth to node
        }
        return requireNotNull(root)
    }

    /** The whole page as the shell tree's helper reports it, child indices included. */
    fun shellSnapshot(dump: String): NodeSnapshot = parse(dump).toSnapshot(index = 0)

    /** The page as the accessibility service gets it: without the DATA_SENSITIVE nodes. */
    fun acsTree(dump: String): TestACSNodeInfo = parse(dump).toTestNode()

    /** Original child indices from the root to the first node with [viewId], see ShellSnapshotNode.pathIndices. */
    fun NodeSnapshot.pathTo(viewId: String): List<Int>? {
        if (viewIdResourceName == viewId) return emptyList()
        for (child in children) {
            child.pathTo(viewId)?.let { return listOf(child.index) + it }
        }
        return null
    }

    fun NodeSnapshot.findById(viewId: String): NodeSnapshot? {
        if (viewIdResourceName == viewId) return this
        return children.firstNotNullOfOrNull { it.findById(viewId) }
    }

    private fun DumpNode.toSnapshot(index: Int): NodeSnapshot = NodeSnapshot(
        index = index,
        text = text,
        contentDescription = contentDescription,
        className = className,
        packageName = SETTINGS_PKG,
        viewIdResourceName = viewId,
        isClickable = isClickable,
        isEnabled = true,
        isCheckable = false,
        isScrollable = false,
        isFocused = false,
        isAccessibilityFocused = false,
        left = bounds.left,
        top = bounds.top,
        right = bounds.right,
        bottom = bounds.bottom,
        children = children.mapIndexed { i, child -> child.toSnapshot(i) },
    )

    private fun DumpNode.toTestNode(): TestACSNodeInfo = TestACSNodeInfo(
        text = text,
        contentDescription = contentDescription,
        className = className,
        packageName = SETTINGS_PKG,
        viewIdResourceName = viewId,
        isClickable = isClickable,
        isEnabled = true,
        screenBoundsOverride = bounds,
    ).also { node ->
        children.filterNot { it.isDataSensitive }.forEach { node.addChild(it.toTestNode()) }
    }
}
