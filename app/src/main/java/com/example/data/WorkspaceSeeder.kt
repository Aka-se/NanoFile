package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object WorkspaceSeeder {

    const val WORKSPACE_DIR_NAME = "FolioWorkspace"

    fun workspaceRoot(context: Context): File {
        val dir = File(context.filesDir, WORKSPACE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun ensureSeeded(context: Context): Set<String> = withContext(Dispatchers.IO) {
        val root = workspaceRoot(context)
        val project1 = File(root, "01_静安艺术馆")
        val project2 = File(root, "02_西湖茶室改造")
        val defaultPins = setOf(
            FileRepository.localId(project1),
            FileRepository.localId(project2)
        )

        if (root.listFiles()?.isNotEmpty() == true) {
            return@withContext defaultPins
        }

        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val day = 86_400_000L

        // Project 1: 01_静安艺术馆 (Rich multi-level + mixed files & folders)
        val p1Renders = File(project1, "效果图定稿").apply { mkdirs() }
        val p1RendersHistory = File(p1Renders, "历史迭代").apply { mkdirs() }
        val p1Pdf = File(project1, "汇报文本与PDF").apply { mkdirs() }
        val p1Materials = File(project1, "空间材质与灯具").apply { mkdirs() }
        val p1Construction = File(project1, "施工参考与节点").apply { mkdirs() }

        // Mixed files directly inside 01_静安艺术馆
        writeText(
            File(project1, "项目总览与交付清单.md"),
            """
            # 静安艺术馆 · 室内与光影终审资料
            
            - 项目阶段：终审定稿（2026 Q2）
            - 主创团队：空间设计一组 / 照明专项组
            - 当前重点：中庭天窗漫反射调优、橡木座椅节点复核
            
            ## 本周交付项
            1. 效果图定稿（含中庭、入口光影、细节近景共 4 张）
            2. 终审完整汇报 PDF（3 页精简版，适配移动端速览）
            3. 材料与预算汇总表（含洞石、白橡木、阳极氧化铝单价）
            """.trimIndent(),
            now - 2 * hour
        )
        writeText(
            File(project1, "材料与预算汇总表.csv"),
            """
            编号,材料名称,应用区域,规格,数量,预估单价(元)
            M-01,米白哑光洞石,中庭地面与柱面,1200x600x25mm,420㎡,680
            M-02,天然白橡木实木板,观众长椅与扶手,45mm拼板,135㎡,920
            M-03,细砂阳极氧化铝,吊灯与踢脚收口,3mm折弯,260延米,310
            M-04,透光雾面玻璃,中庭天窗滤光层,12+12夹胶,180㎡,1150
            M-05,本白肌理亚麻,休息区声学软包,幅宽145cm,95㎡,240
            """.trimIndent(),
            now - 5 * hour
        )
        generateSamplePdf(
            file = File(project1, "静安艺术馆_终审汇报方案.pdf"),
            title = "静安艺术馆 · 空间终审汇报",
            subtitle = "建筑室内与自然光影专项 · 2026.06",
            accentColor = Color.parseColor("#2F6FED"),
            pages = listOf(
                PdfPageSpec(
                    heading = "01 / 中庭光影策略",
                    bullets = listOf(
                        "顶部三角网格采光天窗搭配双层雾面滤光玻璃，消除展品直射眩光。",
                        "弧形白灰泥墙面与低饱和水磨石地面共同构成高反射柔和漫射场。",
                        "观众长椅采用连续曲面天然白橡木，平衡空间冷暖色调比例。"
                    ),
                    tableHeader = listOf("空间分区", "照度目标", "色温", "显色指数"),
                    tableRows = listOf(
                        listOf("中央采光中庭", "320 lx", "4000K", "Ra ≥ 95"),
                        listOf("主画廊展墙", "200 lx", "3500K", "Ra ≥ 97"),
                        listOf("静思休息长廊", "150 lx", "3000K", "Ra ≥ 92")
                    )
                ),
                PdfPageSpec(
                    heading = "02 / 核心材质比例与收口",
                    bullets = listOf(
                        "大面积白墙占视觉面积 62%，确保艺术作品成为绝对主角。",
                        "米白洞石与白橡木构成触觉温润层，集中在人视高度 1.2m 以下。",
                        "所有金属收口统一采用细砂阳极氧化本色铝，缝宽控制在 6mm。"
                    ),
                    tableHeader = listOf("材料类别", "占比", "防火等级", "打样状态"),
                    tableRows = listOf(
                        listOf("哑光艺术灰泥", "62%", "A1 级", "已封样"),
                        listOf("米白洞石板", "18%", "A1 级", "已封样"),
                        listOf("天然白橡木", "12%", "B1 级", "复核中")
                    )
                ),
                PdfPageSpec(
                    heading = "03 / 下阶段施工节点排期",
                    bullets = listOf(
                        "6月24日：完成钢结构天窗龙骨及漫反射膜现场实体样板段验收。",
                        "7月05日：白橡木长椅工厂预拼装核对弧度与接缝。",
                        "7月18日：灯具进场调试与全馆照度实测。"
                    ),
                    tableHeader = listOf("里程碑", "计划日期", "负责团队", "状态"),
                    tableRows = listOf(
                        listOf("天窗样板验收", "06-24", "幕墙专项", "进行中"),
                        listOf("家具工厂预拼", "07-05", "室内一组", "排期中"),
                        listOf("照明联调验收", "07-18", "照明专项", "待启动")
                    )
                )
            ),
            timestamp = now - 3 * hour
        )

        // Subfolder: 效果图定稿
        copyDrawableToFile(context, R.drawable.img_sample_atrium_1797733763527, File(p1Renders, "中庭自然光_终稿.jpg"), now - 1 * hour)
        copyDrawableToFile(context, R.drawable.img_sample_materials_1797733764311, File(p1Renders, "核心材质质感组合_V3.jpg"), now - 4 * hour)
        copyDrawableToFile(context, R.drawable.img_sample_lighting_1797733763444, File(p1Renders, "展廊柱形吊灯实景_V2.jpg"), now - 8 * hour)
        copyDrawableToFile(context, R.drawable.img_sample_atrium_1797733763527, File(p1RendersHistory, "中庭天窗光影_V1初稿.jpg"), now - 4 * day)
        writeText(
            File(p1RendersHistory, "渲染修改记录.txt"),
            "V1 -> V2：调亮中庭顶部漫射光，降低地面反光强度。\nV2 -> 终稿：橡木长椅材质微调为暖色哑光漆，补充人物比例参考。",
            now - 2 * day
        )

        // Subfolder: 汇报文本与PDF
        generateSamplePdf(
            file = File(p1Pdf, "灯光照度分析报告.pdf"),
            title = "静安艺术馆 · 灯光照度专项分析",
            subtitle = "自然光与人工照明协同模拟",
            accentColor = Color.parseColor("#0F766E"),
            pages = listOf(
                PdfPageSpec(
                    heading = "冬夏至日自然光模拟结论",
                    bullets = listOf(
                        "夏至正午中庭地面峰值照度控制在 480 lx 以内，无过曝光斑。",
                        "冬至阴天由隐藏式 4000K 洗墙线性灯自动补足至 260 lx。"
                    ),
                    tableHeader = listOf("工况", "天窗透光率", "地面均照度", "眩光 UGR"),
                    tableRows = listOf(
                        listOf("夏至晴天", "34%", "440 lx", "15.2"),
                        listOf("春秋多云", "34%", "310 lx", "13.8"),
                        listOf("夜间展陈", "0%", "240 lx", "12.4")
                    )
                )
            ),
            timestamp = now - 6 * hour
        )
        writeText(
            File(p1Pdf, "甲方评审纪要_0618.md"),
            """
            # 甲方终审会议纪要（2026-06-18）
            
            - 确认中庭白灰泥 + 白橡木整体氛围，无需额外装饰造型。
            - 要求补充灯具维护检修方式说明，已同步至《灯具选型参数表.csv》。
            - 下周二发送最终 PDF 汇报稿至运营团队邮箱。
            """.trimIndent(),
            now - 1 * day
        )

        // Subfolder: 空间材质与灯具
        copyDrawableToFile(context, R.drawable.img_sample_materials_1797733764311, File(p1Materials, "主空间材质情绪板.jpg"), now - 9 * hour)
        copyDrawableToFile(context, R.drawable.img_sample_lighting_1797733763444, File(p1Materials, "Lumen雾面柱形吊灯.jpg"), now - 12 * hour)
        writeText(
            File(p1Materials, "灯具选型参数表.csv"),
            """
            型号,名称,功率,色温,安装方式,单价(元)
            LM-P01,Lumen雾面柱形吊灯,18W,3000K,吊杆悬装,2480
            LM-T08,防眩磁吸轨道射灯,12W,3500K,暗装预埋,680
            LM-W03,隐藏式洗墙灯带,14W/m,4000K,铝槽嵌装,195
            LM-S02,地脚引导小夜灯,3W,2700K,踢脚线内嵌,220
            """.trimIndent(),
            now - 14 * hour
        )
        writeText(
            File(p1Materials, "石材打样说明.txt"),
            "米白洞石需采用半哑光防护处理，保留天然微孔但做透明防污封孔，避免人流区积灰。",
            now - 2 * day
        )

        // Subfolder: 施工参考与节点
        writeText(
            File(p1Construction, "施工节点复核清单.csv"),
            """
            节点编号,部位,图号,审核人,复核状态
            D-101,天窗钢梁与石膏板阴角,A-301,陈工,已确认
            D-102,白橡木长椅隐形钢支架,F-204,林工,待微调
            D-103,洞石踢脚与铝条收口,A-309,陈工,已确认
            """.trimIndent(),
            now - 1 * day
        )
        generateSamplePdf(
            file = File(p1Construction, "幕墙交接节点说明.pdf"),
            title = "幕墙与室内吊顶交接节点",
            subtitle = "施工深化参考图册 · A-301",
            accentColor = Color.parseColor("#334155"),
            pages = listOf(
                PdfPageSpec(
                    heading = "阴角脱缝与检修口构造",
                    bullets = listOf(
                        "石膏板吊顶与玻璃幕墙竖框之间预留 18mm 黑色影缝。",
                        "窗帘盒内嵌电动遮阳卷帘轨道，检修口净宽不小于 160mm。"
                    ),
                    tableHeader = listOf("构件", "材质", "厚度", "表面处理"),
                    tableRows = listOf(
                        listOf("影缝铝型材", "6063-T5", "2.0mm", "氟碳哑黑"),
                        listOf("防火封堵板", "岩棉+镀锌板", "50mm", "防锈底漆")
                    )
                )
            ),
            timestamp = now - 3 * day
        )

        // Project 2: 02_西湖茶室改造
        val p2Renders = File(project2, "庭院光影渲染").apply { mkdirs() }
        val p2Drawings = File(project2, "施工图PDF").apply { mkdirs() }

        copyDrawableToFile(context, R.drawable.img_sample_teahouse_1797733764356, File(p2Renders, "茶室庭院午后光影.jpg"), now - 7 * hour)
        copyDrawableToFile(context, R.drawable.img_sample_materials_1797733764311, File(p2Renders, "石灰石与杉木色板.jpg"), now - 20 * hour)
        writeText(
            File(project2, "茶室改造预算明细.csv"),
            """
            分项,内容说明,单位,数量,金额(元)
            硬装木作,花旗松实木格栅移门,㎡,48,57600
            地面石材,浅灰青石火烧面铺装,㎡,86,38700
            庭院景观,青苔石钵与循环水景,套,1,24500
            家具茶席,定制胡桃木矮桌与坐垫,组,4,31200
            """.trimIndent(),
            now - 10 * hour
        )
        generateSamplePdf(
            file = File(p2Drawings, "茶室平面与立面图说明.pdf"),
            title = "西湖茶室改造 · 平面与格栅立面",
            subtitle = "方案深化图说 · 比例 1:50",
            accentColor = Color.parseColor("#8B5E3C"),
            pages = listOf(
                PdfPageSpec(
                    heading = "空间动线与庭院对景",
                    bullets = listOf(
                        "南侧通高超白玻落地窗将水钵庭院与红枫影引入茶席。",
                        "东侧 45mm 竖向杉木格栅可折叠开启，兼具采光与私密性。"
                    ),
                    tableHeader = listOf("区域", "净面积", "地面标高", "顶面材质"),
                    tableRows = listOf(
                        listOf("主茶席廊", "42㎡", "+0.150", "原木椽条吊顶"),
                        listOf("枯山水小院", "28㎡", "±0.000", "露天")
                    )
                )
            ),
            timestamp = now - 2 * day
        )
        writeText(
            File(p2Drawings, "木格栅大样说明.txt"),
            "格栅单根截面 32x65mm，中心距 75mm，表面涂刷植物木蜡油两遍，保留自然木纹触感。",
            now - 3 * day
        )

        // Project 3: 03_Lumen工业灯具
        val project3 = File(root, "03_Lumen工业灯具").apply { mkdirs() }
        val p3Photos = File(project3, "外观实拍与材质").apply { mkdirs() }
        copyDrawableToFile(context, R.drawable.img_sample_lighting_1797733763444, File(p3Photos, "Lumen柱形吊灯实拍.jpg"), now - 16 * hour)
        copyDrawableToFile(context, R.drawable.img_sample_materials_1797733764311, File(p3Photos, "铝材与雾面玻璃对比.jpg"), now - 2 * day)
        writeText(
            File(project3, "BOM物料成本表.csv"),
            """
            料号,零件名称,工艺,单件成本(元),供应商
            L-01,CNC滚花铝端盖,阳极氧化本色,64.5,苏州精工
            L-02,高硼硅酸洗灯罩,吹制+双面蒙砂,42.0,嘉兴光学
            L-03,COB高显指模组,Ra97/3000K,58.0,深圳光研
            L-04,编织硅胶吊线,1.8m阻燃,15.5,东莞线材
            """.trimIndent(),
            now - 18 * hour
        )
        generateSamplePdf(
            file = File(project3, "Lumen_产品规格书.pdf"),
            title = "Lumen P01 吊灯产品规格书",
            subtitle = "工业设计交付版 · Rev 2.1",
            accentColor = Color.parseColor("#1E293B"),
            pages = listOf(
                PdfPageSpec(
                    heading = "光学与结构核心参数",
                    bullets = listOf(
                        "灯体直径 Ø78mm，高度 310mm，净重 1.45kg。",
                        "支持 DALI / 0-10V 无频闪调光，柔和 360° 匀光扩散。"
                    ),
                    tableHeader = listOf("参数项", "标准值"),
                    tableRows = listOf(
                        listOf("额定功率", "18W"),
                        listOf("光通量", "1420 lm"),
                        listOf("防护等级", "IP40")
                    )
                )
            ),
            timestamp = now - 26 * hour
        )

        // Project 4: 04_参考素材库
        val project4 = File(root, "04_参考素材库").apply { mkdirs() }
        val p4Stone = File(project4, "石材与木饰面").apply { mkdirs() }
        val p4Light = File(project4, "公共空间光影").apply { mkdirs() }
        copyDrawableToFile(context, R.drawable.img_sample_materials_1797733764311, File(p4Stone, "洞石白橡木与亚麻组合.jpg"), now - 3 * day)
        writeText(
            File(p4Stone, "材料供应商清单.csv"),
            """
            类别,供应商,常备样本,联系城市
            洞石与石灰石,润石坊建材,米白/暖灰洞石,上海
            白橡木饰面,林语木业,直纹/山纹实木皮,杭州
            特种玻璃,澄光玻璃,雾面夹胶/超白玻,苏州
            """.trimIndent(),
            now - 5 * day
        )
        copyDrawableToFile(context, R.drawable.img_sample_atrium_1797733763527, File(p4Light, "天窗漫射中庭参考.jpg"), now - 4 * day)
        copyDrawableToFile(context, R.drawable.img_sample_teahouse_1797733764356, File(p4Light, "木格栅斑驳投影参考.jpg"), now - 5 * day)

        // Project 5: 05_归档合同与报价
        val project5 = File(root, "05_归档合同与报价").apply { mkdirs() }
        writeText(
            File(project5, "季度回款进度表.csv"),
            """
            项目名称,阶段,应收金额(万),状态,预计日期
            静安艺术馆,终审节点,36.0,已开票,2026-06-30
            西湖茶室改造,施工图阶段,18.5,已到账,2026-05-20
            Lumen工业灯具,量产首付,12.0,待确认,2026-07-10
            """.trimIndent(),
            now - 6 * day
        )
        writeText(
            File(project5, "归档命名规范.txt"),
            "项目目录统一采用「两位序号_项目简称」格式。\n终稿文件以「_终稿」或版本号「_V3」结尾，便于按名称排序与附件快速核对。",
            now - 7 * day
        )
        generateSamplePdf(
            file = File(project5, "设计服务合同范本_2026.pdf"),
            title = "空间与产品设计服务合同范本",
            subtitle = "标准归档文本 · 2026 版",
            accentColor = Color.parseColor("#475569"),
            pages = listOf(
                PdfPageSpec(
                    heading = "交付成果与知识产权条款",
                    bullets = listOf(
                        "乙方按概念方案、深化设计、施工图配合三阶段提交电子版成果。",
                        "图纸与模型文件以 PDF 与通用格式同步交付并留存确认记录。"
                    ),
                    tableHeader = listOf("阶段", "付款比例", "交付形式"),
                    tableRows = listOf(
                        listOf("方案启动", "30%", "任务书确认"),
                        listOf("终审定稿", "40%", "效果图 + PDF 汇报"),
                        listOf("竣工验收", "30%", "全套深化文档")
                    )
                )
            ),
            timestamp = now - 8 * day
        )

        defaultPins
    }

    private fun copyDrawableToFile(context: Context, resId: Int, target: File, timestamp: Long) {
        try {
            val bitmap = BitmapFactory.decodeResource(context.resources, resId) ?: return
            FileOutputStream(target).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            bitmap.recycle()
            target.setLastModified(timestamp)
        } catch (_: Exception) {
        }
    }

    private fun writeText(file: File, content: String, timestamp: Long) {
        file.writeText(content, Charsets.UTF_8)
        file.setLastModified(timestamp)
    }

    private data class PdfPageSpec(
        val heading: String,
        val bullets: List<String>,
        val tableHeader: List<String>,
        val tableRows: List<List<String>>
    )

    private fun generateSamplePdf(
        file: File,
        title: String,
        subtitle: String,
        accentColor: Int,
        pages: List<PdfPageSpec>,
        timestamp: Long
    ) {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842

        val bgPaint = Paint().apply { color = Color.WHITE }
        val accentPaint = Paint().apply { color = accentColor }
        val softBandPaint = Paint().apply { color = Color.parseColor("#F5F7FA") }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#E2E6EC")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#14171F")
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#646C79")
            textSize = 13f
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#14171F")
            textSize = 16f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2B303A")
            textSize = 12.5f
        }
        val tableHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#47505E")
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#8D95A3")
            textSize = 10f
        }

        pages.forEachIndexed { index, spec ->
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
            val page = document.startPage(pageInfo)
            val canvas: Canvas = page.canvas

            canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)
            // Crisp top accent bar
            canvas.drawRect(44f, 44f, 92f, 50f, accentPaint)

            // Header
            canvas.drawText(title, 44f, 82f, titlePaint)
            canvas.drawText(subtitle, 44f, 106f, subtitlePaint)
            canvas.drawLine(44f, 124f, pageWidth - 44f, 124f, borderPaint)

            // Section Heading
            var y = 166f
            canvas.drawText(spec.heading, 44f, y, headingPaint)
            y += 30f

            // Bullets with simple CJK line wrapping
            spec.bullets.forEach { bullet ->
                canvas.drawCircle(50f, y - 4f, 2.8f, accentPaint)
                val wrapped = wrapText(bullet, bodyPaint, pageWidth - 116f)
                wrapped.forEach { line ->
                    canvas.drawText(line, 64f, y, bodyPaint)
                    y += 22f
                }
                y += 10f
            }

            // Clean structured table
            y += 18f
            val tableLeft = 44f
            val tableRight = pageWidth - 44f
            val colCount = spec.tableHeader.size.coerceAtLeast(1)
            val colWidth = (tableRight - tableLeft) / colCount
            val rowHeight = 34f

            canvas.drawRoundRect(
                RectF(tableLeft, y, tableRight, y + rowHeight),
                6f,
                6f,
                softBandPaint
            )
            spec.tableHeader.forEachIndexed { c, header ->
                canvas.drawText(header, tableLeft + c * colWidth + 12f, y + 22f, tableHeadPaint)
            }
            y += rowHeight

            spec.tableRows.forEach { row ->
                canvas.drawLine(tableLeft, y, tableRight, y, borderPaint)
                row.forEachIndexed { c, cell ->
                    canvas.drawText(cell, tableLeft + c * colWidth + 12f, y + 22f, bodyPaint)
                }
                y += rowHeight
            }
            canvas.drawLine(tableLeft, y, tableRight, y, borderPaint)

            // Subtle architectural diagram wireframe box on page 1 for unmistakable visual preview
            if (index == 0) {
                val cardTop = y + 36f
                val cardRect = RectF(44f, cardTop, pageWidth - 44f, (cardTop + 170f).coerceAtMost(pageHeight - 80f))
                canvas.drawRoundRect(cardRect, 12f, 12f, softBandPaint)
                canvas.drawRoundRect(cardRect, 12f, 12f, borderPaint)
                val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentColor
                    alpha = 45
                    strokeWidth = 1.5f
                    style = Paint.Style.STROKE
                }
                canvas.drawRect(cardRect.left + 28f, cardRect.top + 26f, cardRect.right - 140f, cardRect.bottom - 26f, gridPaint)
                canvas.drawLine(cardRect.left + 28f, cardRect.centerY(), cardRect.right - 140f, cardRect.centerY(), gridPaint)
                canvas.drawCircle(cardRect.right - 76f, cardRect.centerY(), 34f, gridPaint)
                canvas.drawText("图面示意 · 空间比例与采光轴线", cardRect.left + 28f, cardRect.bottom - 10f, footerPaint)
            }

            // Footer
            canvas.drawLine(44f, pageHeight - 54f, pageWidth - 44f, pageHeight - 54f, borderPaint)
            canvas.drawText("简匣工作区 · 文档直览", 44f, pageHeight - 32f, footerPaint)
            canvas.drawText("${index + 1} / ${pages.size}", pageWidth - 78f, pageHeight - 32f, footerPaint)

            document.finishPage(page)
        }

        try {
            FileOutputStream(file).use { out ->
                document.writeTo(out)
            }
            file.setLastModified(timestamp)
        } finally {
            document.close()
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        var current = StringBuilder()
        for (ch in text) {
            val candidate = current.toString() + ch
            if (paint.measureText(candidate) > maxWidth && current.isNotEmpty()) {
                result.add(current.toString())
                current = StringBuilder(ch.toString())
            } else {
                current.append(ch)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }
}
