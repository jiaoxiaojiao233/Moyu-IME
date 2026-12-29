package dev.moyu.app

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.widget.*
import dev.moyu.ai.Answers
import dev.moyu.ai.ChatFailure
import dev.moyu.core.*
import dev.moyu.overlay.BubbleService
import dev.moyu.overlay.OverlayColor
import kotlinx.coroutines.*
import org.json.JSONArray
import java.util.UUID

class MainActivity:Activity(){
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val ai get()=(application as MoyuApp).assistant
    private val cfg get()=ai.config
    private lateinit var content:LinearLayout
    private lateinit var scroll:ScrollView
    private val night get()=resources.configuration.uiMode and 48==32
    private val ink get()=if(night) 0xffedf7f3.toInt() else 0xff142f30.toInt()
    private val sub get()=if(night) 0xffacc4c4.toInt() else 0xff52696b.toInt()
    private val accent get()=if(night) 0xff9cdec6.toInt() else 0xff126358.toInt()
    private var page="首页"
    private var testJob:Job?=null
    private var colorPicker:AlertDialog?=null
    private var ready=false
    private fun dp(i:Int)=(resources.displayMetrics.density*i).toInt()
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        scroll=ScrollView(this).apply {
            setBackgroundColor(if(night)0xff111b1e.toInt() else 0xffedf3f2.toInt())
            setOnApplyWindowInsetsListener {v,i->
                val s=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                v.setPadding(s.left,s.top,s.right,s.bottom);i
            }
        }
        content=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(18),dp(20),dp(18),dp(40))
        }
        scroll.addView(content)
        setContentView(scroll)
        scope.launch { cfg.awaitReady();ready=true;show("首页") }
    }
    override fun onResume(){
        super.onResume()
        if(ready && page=="首页")show("首页")
    }
    override fun onDestroy(){
        colorPicker?.dismiss()
        scope.cancel()
        super.onDestroy()
    }
    private val back=android.window.OnBackInvokedCallback { show(if(page=="编辑模型") "模型" else "首页") }
    private fun LinearLayout.label(s:String,size:Int=15,color:Int=ink,bold:Boolean=false):TextView {
        val t=TextView(this@MainActivity).apply {
            text=s;textSize=size.toFloat();setTextColor(color);setPadding(0,dp(6),0,dp(6))
            if(bold)typeface=Typeface.DEFAULT_BOLD
            setLineSpacing(dp(2).toFloat(),1f)
        }
        addView(t)
        return t
    }
    private fun card(title:String,body:LinearLayout.()->Unit) {
        val box=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(17),dp(12),dp(17),dp(14))
            background=GradientDrawable().apply {
                cornerRadius=dp(20).toFloat()
                setColor(if(night)0xff203034.toInt() else Color.WHITE)
            }
            label(title,17,ink,true)
            body()
        }
        content.addView(box,LinearLayout.LayoutParams(-1,-2).apply {topMargin=dp(12)})
    }
    private fun LinearLayout.button(s:String,primary:Boolean=false,cb:()->Unit){
        addView(Button(this@MainActivity).apply {
            text=s;textSize=15f;isAllCaps=false
            backgroundTintList=android.content.res.ColorStateList.valueOf(
                if(primary)0xff126358.toInt() else if(night)0xff29443f.toInt() else 0xffe3f2ec.toInt())
            setTextColor(if(primary)Color.WHITE else accent)
            setOnClickListener {cb()}
        },-1,-2)
    }
    private fun LinearLayout.setting(name:String,key:String,default:Boolean=false,detail:String=""){
        val sw=Switch(this@MainActivity).apply {
            text=name;textSize=15f;setTextColor(ink);minimumHeight=dp(48)
            isChecked=cfg.flag(key,default)
            setOnCheckedChangeListener {_,v->cfg.set(key,v)}
        }
        addView(sw,-1,-2)
        if(detail.isNotEmpty())label(detail,13,sub)
    }
    private fun LinearLayout.select(title:String,values:List<String>,initial:String,key:String=""):Spinner {
        val row=LinearLayout(this@MainActivity).apply {gravity=Gravity.CENTER_VERTICAL}
        val item=row.label(title,15)
        item.layoutParams=LinearLayout.LayoutParams(0,-2,1f)
        val spinner=Spinner(this@MainActivity).apply {
            adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,values)
            setSelection(values.indexOf(initial).coerceAtLeast(0))
            if(key.isNotEmpty())onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
                private var last=initial
                override fun onNothingSelected(parent:AdapterView<*>?)=Unit
                override fun onItemSelected(p:AdapterView<*>?,v:View?,i:Int,id:Long){
                    if(values[i]!=last){last=values[i];cfg.set(key,last)}
                }
            }
        }
        row.addView(spinner,LinearLayout.LayoutParams(-2,dp(50)))
        addView(row,-1,-2)
        return spinner
    }
    private fun LinearLayout.slider(name:String,key:String,min:Int,max:Int,initial:Int,unit:String){
        val title=label("$name    "+cfg.int(key,initial)+unit)
        addView(SeekBar(this@MainActivity).apply {
            this.max=max-min
            progress=cfg.int(key,initial)-min
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(s:SeekBar){}
                override fun onStopTrackingTouch(s:SeekBar){cfg.set(key,s.progress+min)}
                override fun onProgressChanged(s:SeekBar,v:Int,user:Boolean){title.text="$name    "+(min+v)+unit}
            })
        },-1,dp(40))
    }
    private fun LinearLayout.field(title:String,value:String="",secret:Boolean=false,lines:Int=1):EditText{
        label(title,13,sub)
        val t=EditText(this@MainActivity).apply {
            textSize=16f;isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
            inputType=InputType.TYPE_CLASS_TEXT or when {secret->InputType.TYPE_TEXT_VARIATION_PASSWORD;lines>1->InputType.TYPE_TEXT_FLAG_MULTI_LINE;else->InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS}
            maxLines=lines;setText(value);imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        addView(t,-1,-2)
        return t
    }
    private fun show(name:String,p:Profile?=null){
        if(page=="编辑模型" && name!=page) testJob?.cancel()
        if(page!="首页") onBackInvokedDispatcher.unregisterOnBackInvokedCallback(back)
        val secure = WindowManager.LayoutParams.FLAG_SECURE
        if(name=="模型" || name=="编辑模型") {
            window.addFlags(secure)
        } else if(window.attributes.flags and secure != 0) {
            // Only expose the replacement page after its first frame was committed.
            window.decorView.viewTreeObserver.registerFrameCommitCallback {
                if(!isDestroyed && page!="模型" && page!="编辑模型") window.clearFlags(secure)
            }
        }
        page=name;content.removeAllViews();scroll.scrollTo(0,0)
        if(name!="首页"){
            onBackInvokedDispatcher.registerOnBackInvokedCallback(0,back)
            content.label("‹   墨蛟输入法助手",16,accent,true).apply { minimumHeight=dp(44);setOnClickListener {back.onBackInvoked()} }
        }
        content.label(if(name=="首页")"墨蛟输入法助手" else name,29,ink,true)
        when(name){
            "首页"->home()
            "模型"->models()
            "编辑模型"->edit(p)
            "输入与窗口"->card("输入与窗口"){
                setting("键盘弹出时避让","avoidIme",true)
                slider("无法判断键盘高度时底部预留","dock",0,480,0," dp")
                setting("允许双击快捷提交","quickClip",false,"双击设为剪贴板时，可直接将普通文本发给当前模型。敏感检测可能漏判。")
                setting("显示复制并返回","returnAction",true)
                setting("默认展开长回答","expandAnswers",false)
            }
            "外观设置"->{
                card("问答面板"){
                    select("外观",listOf("跟随系统","浅色","深色"),cfg["theme","跟随系统"],"theme")
                }
                overlayPalette()
            }
            "关于墨蛟"->card("墨蛟输入法助手"){
                label("0.2.0-beta12 · GPL-3.0-or-later")
                label("单击查看只读回答，浮层内可进入编辑追问。双击处理剪贴板，长按截图。选文回传不使用剪贴板。")
            }
            "悬浮球"->bubble()
            "截图识别"->capture()
            "文字回填"->answerInsertSettings()
            "答案处理"->policies()
            "隐私与诊断"->privacy()
        }
    }
    private fun home(){
        content.label("沿用当前输入法   ·   随时提问",15,sub)
        if(cfg.flag("upgraded") && !cfg.flag("upgradeSeen")) card("墨语已升级为墨蛟") {
            label("原模型与偏好继续沿用。可选的墨蛟回填键盘可在「文字回填」设置中启用。")
            button("知道了"){scope.launch { cfg.update(mapOf("upgradeSeen" to "true"));show("首页") }}
        }
        card("AI 问答"){
            label("文本  "+(cfg.active()?.name?:"未配置")+"    /    视觉  "+(cfg.active(true)?.name?:"未配置"),14,sub)
            setting("允许发送主动提交的问题","consent",false,"模型服务商可能保留内容。视觉模式发送图片，离线 OCR 模式只发送文字。")
            button("管理模型",true){show("模型")}
            button("开始提问"){ai.open()}
            button("查看只读回答"){ai.open("result")}
            label("只读浮层需要悬浮窗权限；编辑追问和选文处理仍会打开输入页面。",13,sub)
        }
        card("悬浮球 · "+if(BubbleService.running)"运行中" else "未运行"){
            label(if(Settings.canDrawOverlays(this@MainActivity)) "悬浮权限已授权" else "未授权，仍可从首页提问")
            button("管理悬浮球"){show("悬浮球")}
        }
        card("偏好设置"){
            listOf("输入与窗口","悬浮球","截图识别","文字回填","答案处理","外观设置","隐私与诊断","关于墨蛟").forEach { name->
                label(name+"     ›",16,ink).apply {
                    gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(48)
                    setOnClickListener {show(name)}
                }
            }
        }
    }
    private fun answerInsertSettings(){
        card("可选输入法"){
            label("平时使用当前键盘。需要时切换到「墨蛟文字回填」，点「中／英」切换离线拼音和英文。长按键盘上方的图标可查看功能名称。")
            label("可以照常选中和复制文字。长按退格连续删除，松手或滑出按键即停。",14,sub)
            label("将光标放在普通文本框中，点「预览当前回答」，检查后点「确认插入」。只提交当前回答，不使用剪贴板。",14,sub)
            label("长回答可逐段预览，默认插入全文。输入框有字数限制时，可勾选「仅插本段」。插入中移动光标或打字会停止后续分段。",14,sub)
            button("打开系统输入法设置",true){
                runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                    .onFailure { notice("请在系统设置中搜索「输入法」") }
            }
        }
    }
    private fun overlayPalette()=card("悬浮窗颜色"){
        label("悬浮球、只读回答和问答面板使用同一配色。",13,sub)
        val choices=mutableMapOf<OverlayColor,TextView>()
        var active=OverlayColor.from(cfg[OverlayColor.KEY])
        var custom=OverlayColor.custom(active.name) ?: OverlayColor.custom(cfg[OverlayColor.LAST_CUSTOM])
        val edit=TextView(this@MainActivity).apply {
            gravity=Gravity.CENTER
            minimumHeight=dp(48)
            textSize=15f
            isFocusable=true
        }
        fun selectColor(selected:OverlayColor){
            active=selected
            choices.forEach { (color,view)->
                view.isSelected=color==selected
                view.text=if(view.isSelected)"✓ "+color.title else color.title
            }
            val saved=custom
            edit.isSelected=selected==saved
            edit.text=(if(edit.isSelected)"✓ " else "")+"自定义颜色"+(saved?.let{"  "+it.name} ?: "")+"   ›"
            edit.setTextColor(saved?.foreground ?: accent)
            edit.background=GradientDrawable().apply {
                cornerRadius=dp(12).toFloat()
                setColor(saved?.fill ?: Color.TRANSPARENT)
                setStroke(dp(1),saved?.outline ?: accent)
            }
        }
        edit.setOnClickListener {
            colorPicker=showColorPicker(custom ?: active){color->
                scope.launch {
                    try {
                        cfg.update(mapOf(OverlayColor.KEY to color.name,OverlayColor.LAST_CUSTOM to color.name))
                        custom=color
                        selectColor(color)
                    }catch(_:java.io.IOException){notice("颜色保存失败，请重试")}
                }
            }.apply {setOnDismissListener { if(colorPicker===this)colorPicker=null }}
        }
        for(group in OverlayColor.presets.chunked(3)){
            val row=LinearLayout(this@MainActivity)
            for(color in group){
                val swatch=TextView(this@MainActivity).apply {
                    gravity=Gravity.CENTER
                    contentDescription=color.title
                    minimumHeight=dp(48)
                    textSize=15f
                    setTextColor(Color.WHITE)
                    background=GradientDrawable().apply {
                        cornerRadius=dp(12).toFloat()
                        setColor(color.fill)
                    }
                    isFocusable=true
                    setOnClickListener {
                        selectColor(color)
                        cfg.set(OverlayColor.KEY,color.name)
                    }
                }
                choices[color]=swatch
                row.addView(swatch,LinearLayout.LayoutParams(0,-2,1f).apply {setMargins(dp(3),dp(4),dp(3),dp(4))})
            }
            addView(row,-1,-2)
        }
        addView(edit,LinearLayout.LayoutParams(-1,-2).apply {setMargins(dp(3),dp(4),dp(3),dp(4))})
        selectColor(active)
    }
    private fun bubble(){
        card("全局入口"){
            label("悬浮球保持可见，需要悬浮窗权限。点击常驻通知即可关闭。",14,sub)
            button("授予悬浮窗权限"){
                runCatching {startActivity(overlayPermissionIntent())}
                    .onFailure {notice("请在系统设置中搜索「悬浮窗」")}
            }
            button("开启悬浮球",true){
                if(!Settings.canDrawOverlays(this@MainActivity))notice("请先授权悬浮窗")
                else {
                    if(checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),81)
                    runCatching {startForegroundService(Intent(this@MainActivity,BubbleService::class.java))}.onFailure {notice("无法启动，请检查系统权限")}
                }
            }
            button("关闭悬浮球"){stopService(Intent(this@MainActivity,BubbleService::class.java))}
            button("添加到快捷设置"){requestBubbleTile()}
            label("下拉控制中心，点「${getString(R.string.bubble_tile)}」即可开关。也可以在编辑快捷设置时手动添加。",14,sub)
        }
        overlayPalette()
        card("手势与外观"){
            val actions=listOf("只读回答","提问","剪贴板","截图","最近回答","复制","关闭")
            select("单击",actions,cfg["tap","只读回答"],"tap")
            select("双击",actions,cfg["double","剪贴板"],"double")
            select("长按",actions,cfg["long","截图"],"long")
            slider("大小","size",36,72,48," dp");slider("不透明度","opacity",25,100,90,"%")
            label("拖动后自动贴边。请求中长按取消，答案出现时轻点查看完整解析。",14,sub)
        }
    }
    private fun requestBubbleTile(){
        val name=getString(R.string.bubble_tile)
        val fallback="请在系统快捷设置的编辑页面添加「$name」"
        runCatching {
            getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(this,BubbleTileService::class.java),getString(R.string.bubble_tile),
                Icon.createWithResource(this,R.drawable.ic_bubble_tile),mainExecutor
            ){ result ->
                when(result){
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> notice("已添加「$name」")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> notice("磁贴已在快捷设置中")
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> Unit
                    else -> notice(fallback)
                }
            }
        }.onFailure {notice(fallback)}
    }
    private fun capture(){
        card("截图方式"){
            select("后端",listOf("Shizuku","系统投影"),cfg["backend","Shizuku"],"backend")
            label("Shizuku 需在本机配对并授权。系统投影可能停止其他录屏，两者不会自动切换。",14,sub)
            button("Shizuku 官方安装与配对说明"){
                runCatching {startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://shizuku.rikka.app/zh-hans/guide/setup/")))}
            }
            button("去启动 Shizuku"){
                packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.let {startActivity(it)}?:notice("未安装 Shizuku")
            }
            button("打开本地截图测试页"){
                if(ai.state.value.busy)notice("请先结束当前请求")
                else startActivity(Intent(this@MainActivity,dev.moyu.capture.CaptureActivity::class.java)
                    .putExtra("diagnostic",true).putExtra("backend",cfg["backend","Shizuku"]))
            }
            label("最近一次悬浮截图 · "+ai.captureReport,14,sub)
            label("仅本次运行显示检查结果，不保存画面。",13,sub)
            label("测试页无需密钥，仅在本机预览。会结束现有多图会话。",14,sub)
        }
        card("提交内容"){
            setting("离线识别后只发送文字","ocr",true,"关闭后，图片将直接发送给视觉模型。")
            setting("多图模式","multi",false,"预览时选「再截一张」返回原应用，再次触发截图继续添加。请在 60 秒内操作。")
            setting("单图跳过预览直接提交","direct",false,"仅适用于单图。已授权的 Shizuku 可不打开页面直接提交全屏；系统投影仍需授权。")
            slider("图片最长边","edge",1024,4096,2048," px")
        }
    }
    private fun policies(){
        card("本地规则"){
            setting("按规则自动复制","auto",false,"可能覆盖剪贴板。无法确认原内容未变化时请手动复制。")
            setting("复制时带上解析","rule.detail",true)
            slider("短填空上限","short",1,16,6," 字")
            val names=listOf("单选","多选","判断","填空","计算","主观","普通问答","未知","多道选择或判断","混合题")
            (Answers.kinds+listOf("batch","mixed")).forEachIndexed { i,type->
                if(type!="unknown")select(names[i],listOf("默认","展示","复制","仅面板"),cfg["rule.$type","默认"],"rule.$type")
            }
            label("信息不足、拒答或输出不完整时不会自动复制。",13,sub)
        }
    }
    private fun privacy(){
        card("数据与权限"){
            label("不记录输入历史，不监听剪贴板，不保存截图或问答历史。会话空闲约 15 分钟后清除。模型凭据通过 Android Keystore 加密。",14,sub)
            button("清空会话"){ai.clear();notice("已清空")}
            button("清除所有模型密钥"){
                AlertDialog.Builder(this@MainActivity).setMessage("清除后需要重新输入密钥。").setNegativeButton("取消",null)
                    .setPositiveButton("清除"){_,_->ai.clear();scope.launch {withContext(Dispatchers.IO){cfg.profiles().forEach {ai.secrets.write(it.id,"")}};notice("已清除")}}.show()
            }
            if(Build.VERSION.SDK_INT>=37)button("配置局域网模型访问"){requestPermissions(arrayOf("android.permission.ACCESS_LOCAL_NETWORK"),83)}
        }
        card("诊断"){
            label("Android API "+Build.VERSION.SDK_INT+"   ·   "+Build.SUPPORTED_ABIS.first()+"\n悬浮球  "+if(BubbleService.running)"运行中" else "未运行")
            label("GPL-3.0-or-later  ·  Vertick / Tesseract / Shizuku API / OkHttp",13,sub)
            button("开源许可"){scope.launch {
                val s=withContext(Dispatchers.IO){assets.open("notices.txt").bufferedReader().use {it.readText()}}
                AlertDialog.Builder(this@MainActivity).setTitle("开源许可").setMessage(s).setPositiveButton("关闭",null).show()
            }}
        }
    }
    private fun models(){
        content.button("添加模型",true){show("编辑模型")}
        cfg.profiles().forEach { p->
            card(p.name){
                label(p.model+"   ·   "+p.base,14,sub)
                button(if(cfg["text"]==p.id)"✓  当前文本模型" else "设为文本模型"){choose("text",p)}
                if(p.vision)button(if(cfg["visual"]==p.id)"✓  当前视觉模型" else "设为视觉模型"){choose("visual",p)}
                button("编辑与测试"){show("编辑模型",p)}
            }
        }
    }
    private fun choose(k:String,p:Profile){
        ai.clear();scope.launch {cfg.update(mapOf(k to p.id));show("模型")}
    }
    private fun edit(p:Profile?){
        val id=p?.id?:UUID.randomUUID().toString()
        card("OpenAI 兼容服务"){
            val name=field("配置名称",p?.name.orEmpty())
            val base=field("Base URL，包含 /v1",p?.base?:"https://api.openai.com/v1")
            val key=field(if(p==null)"API Key" else "API Key · 留空保留原密钥",secret=true)
            val model=field("模型 ID",p?.model.orEmpty())
            val prompt=field("系统提示词",p?.prompt.orEmpty(),lines=4)
            val format=select("输出格式",listOf("prompt","json_schema","json_object","text"),p?.format?:"prompt")
            label("prompt 通过提示词约定结构。text 仅显示原文，不启用自动处理。",13,sub)
            val stream=CheckBox(this@MainActivity).apply {text="流式输出";isChecked=p?.stream?:true}
            val vision=CheckBox(this@MainActivity).apply {text="支持图片输入";isChecked=p?.vision?:false}
            addView(stream);addView(vision)
            val limit=field("最大输出 tokens",(p?.tokens?:4096).toString())
            val temp=field("温度，留空使用服务默认值",p?.temperature?.toString().orEmpty())
            val first=field("首字超时（秒）",(p?.first?:30).toString())
            val total=field("总超时（秒）",(p?.total?:180).toString())
            val note=label("测试会向当前地址发送一条小型请求，可能产生费用。",14,sub)
            fun perform(test:Boolean) {
                if(testJob?.isActive==true)return
                val url=base.text.toString().trim().trimEnd('/')
                val secret=key.text.toString().trim()
                val profile=runCatching {
                    val u=java.net.URI(url)
                    require(u.scheme=="https" && u.host!=null && u.userInfo==null && u.query==null && u.fragment==null)
                    require(name.text.isNotBlank() && model.text.isNotBlank())
                    if(secret.isBlank() && p?.base!=url)error("key")
                    val a=first.text.toString().toInt();val b=total.text.toString().toInt()
                    require(a in 3..300 && b in a..900)
                    Profile(id,name.text.toString().trim(),url,model.text.toString().trim(),prompt.text.toString(),
                        format.selectedItem.toString(),stream.isChecked,vision.isChecked,
                        limit.text.toString().toInt().also {require(it in 16..131072)},a,b,
                        temp.text.toString().takeIf {it.isNotBlank()}?.toDouble()?.also {require(it in 0.0..2.0)})
                }.getOrNull()
                if(profile==null){note.text="请检查名称、HTTPS 地址、模型及数字。新增或修改地址必须填写密钥。";return}
                testJob=scope.launch {
                    try {
                        val actual=secret.ifEmpty {withContext(Dispatchers.IO){ai.secrets.read(id)}.orEmpty()}
                        if(actual.isEmpty()){note.text="请填写密钥";return@launch}
                        if(test){
                            note.text="正在连接…"
                            note.text=ai.test(profile,actual)
                        }else{
                            ai.clear()
                            val dest=if(p!=null && p.base!=url)profile.copy(id=UUID.randomUUID().toString()) else profile
                            withContext(Dispatchers.IO){ai.secrets.write(dest.id,actual)}
                            save(cfg.profiles().filter {it.id!=id}+dest)
                            if(id!=dest.id)withContext(Dispatchers.IO){ai.secrets.write(id,"")}
                            show("模型")
                        }
                    }catch(e:Exception){note.text=if(e is ChatFailure)e.message else "操作未完成，请检查地址、密钥和服务协议"}
                }
            }
            button("保存模型",true){perform(false)}
            button("测试连接"){perform(true)}
            button("从服务获取模型列表"){
                if(testJob?.isActive==true)return@button
                val url=base.text.toString().trim().trimEnd('/')
                val uri=runCatching {java.net.URI(url)}.getOrNull()
                if(uri?.scheme!="https" || uri.host==null || uri.userInfo!=null || uri.query!=null || uri.fragment!=null){
                    note.text="请先填写 HTTPS 服务地址";return@button
                }
                val entered=key.text.toString().trim()
                if(entered.isBlank() && p?.base!=url){note.text="请先填写新地址的密钥";return@button}
                testJob=scope.launch {
                    try {
                        val token=entered.ifEmpty {withContext(Dispatchers.IO){ai.secrets.read(id)}.orEmpty()}
                        if(token.isBlank()){note.text="请填写密钥";return@launch}
                        note.text="正在获取列表…"
                        val query=Profile(id,"",url,"","","text",false,false,256,10,20)
                        val names=ai.models(query,token).toTypedArray()
                        if(names.isEmpty()){note.text="列表为空，可手动填写模型 ID";return@launch}
                        note.text="可手动填写或选择模型，保存后生效"
                        AlertDialog.Builder(this@MainActivity).setTitle("选择模型")
                            .setItems(names){_,i->model.setText(names[i])}.show()
                    }catch(_:Exception){note.text="无法获取列表，可手动填写模型 ID"}
                }
            }
            if(p!=null)button("删除配置"){
                AlertDialog.Builder(this@MainActivity).setMessage("确定删除该配置和密钥？").setNegativeButton("取消",null)
                    .setPositiveButton("删除"){_,_->scope.launch {
                        ai.clear();withContext(Dispatchers.IO){ai.secrets.write(id,"")}
                        save(cfg.profiles().filter {it.id!=id});show("模型")
                    }}.show()
            }
        }
    }
    private suspend fun save(all:List<Profile>){
        val arr=JSONArray()
        all.forEach {arr.put(it.encode())}
        val text=all.firstOrNull {it.id==cfg["text"]}?:all.firstOrNull()
        val visual=all.firstOrNull {it.id==cfg["visual"] && it.vision}?:all.firstOrNull {it.vision}
        cfg.update(mapOf("profiles" to arr.toString(),"text" to text?.id.orEmpty(),"visual" to visual?.id.orEmpty()))
    }
}
