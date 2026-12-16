package dev.moyu.app

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.InputType
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import dev.moyu.ai.Answers
import dev.moyu.ai.ChatFailure
import dev.moyu.core.*
import dev.moyu.overlay.BubbleService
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
    private var ready=false
    private fun dp(i:Int)=(resources.displayMetrics.density*i).toInt()
    override fun onCreate(b:Bundle?){
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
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
    override fun onDestroy(){scope.cancel();super.onDestroy()}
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
        page=name;content.removeAllViews();scroll.scrollTo(0,0)
        if(name!="首页"){
            onBackInvokedDispatcher.registerOnBackInvokedCallback(0,back)
            content.label("‹   墨语输入法",16,accent,true).apply { minimumHeight=dp(44);setOnClickListener {back.onBackInvoked()} }
        }
        content.label(if(name=="首页")"墨语输入法" else name,29,ink,true)
        when(name){
            "首页"->home()
            "模型"->models()
            "编辑模型"->edit(p)
            "键盘"->keyboardSettings()
            "悬浮球"->bubble()
            "截图识别"->capture()
            "答案处理"->policies()
            "隐私与诊断"->privacy()
        }
    }
    private fun keyboardSettings(){
        val prefs=cfg.keyboard()
        card("布局与外观") {
            select("外观",listOf("跟随系统","浅色","深色"),prefs.theme,"theme")
            slider("竖屏键区高度","height",160,320,prefs.heightDp," dp")
            slider("横屏键区高度","keyboard.landscapeHeight",120,240,prefs.landscapeHeightDp," dp")
            slider("按键字号","keyboard.fontSize",16,28,prefs.fontSizeSp," sp")
            select("按键间距（dp）",listOf("0.0","1.0","2.0","2.5","3.0","4.0","5.0","6.0","7.0","8.0"),prefs.gapDp.toString(),"keyboard.gap")
            slider("底部额外安全区","keyboard.bottomInset",0,48,prefs.bottomInsetDp," dp")
            setting("独立数字行","keyboard.numberRow",false)
            setting("显示长按副字符","keyboard.secondaryHints",true)
            label("高度随可用屏幕空间收缩，安全区是在系统导航栏之外额外增加的留白。",13,sub)
        }
        card("触摸与反馈") {
            setting("按键震动","vibrate",true)
            slider("震动强度","keyboard.vibrationStrength",0,100,prefs.vibrationStrength,"%")
            setting("字符预览气泡","keyboard.preview",false)
            slider("长按触发时间","keyboard.longPressMs",250,800,prefs.longPressMs," ms")
            setting("空格左右滑动移动光标","keyboard.spaceCursor",true)
            label("空格点击确认首候选或输入空格；滑动只移动光标。退格长按连续删除，移出或抬手停止。",13,sub)
        }
        card("语言与隐私") {
            val language=select("默认输入语言",listOf("中文","英文"),if(prefs.defaultLanguage=="EN")"英文" else "中文")
            language.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent:AdapterView<*>?)=Unit
                override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){
                    val value=if(position==1)"EN" else "CN"
                    if(value!=cfg.keyboard().defaultLanguage)cfg.set("keyboard.defaultLanguage",value)
                }
            }
            setting("记忆上次输入语言","keyboard.rememberLanguage",true)
            label("普通输入完全离线，不保存输入历史。用户词频学习保持关闭；密码及敏感字段不显示词库候选或获取 AI 内容。",14,sub)
        }
        card("试用与恢复") {
            label("设置保存后会应用到键盘。只恢复键盘偏好，保留模型、截图及悬浮球设置。",13,sub)
            field("试输入 · 仅在当前页保留",lines=4).imeOptions=0
            button("恢复键盘默认设置") {
                AlertDialog.Builder(this@MainActivity).setMessage("恢复键盘布局、触摸和语言默认设置？")
                    .setNegativeButton("取消",null).setPositiveButton("恢复"){_,_->
                        scope.launch {cfg.update(KeyboardPreferences().toMap());show("键盘")}
                    }.show()
            }
        }
    }
    private fun home(){
        val ime=getSystemService(InputMethodManager::class.java)
        val enabled=ime.enabledInputMethodList.any {it.packageName==packageName}
        val chosen=Settings.Secure.getString(contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/")==true
        content.label("离线拼音   ·   按需问答",15,sub)
        card(if(chosen)"✓  已设为默认输入法" else if(enabled)"还差一步" else "开始使用"){
            if(!chosen) {
                label("系统会提示输入法可以接触输入内容。墨语只在你主动提问时发送问题。",14,sub)
                button(if(enabled)"选择墨语输入法" else "在系统中启用",true) {
                    if(enabled) ime.showInputMethodPicker() else startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                }
            }else button("试用键盘",true){show("键盘")}
        }
        card("AI 问答"){
            label("文本  "+(cfg.active()?.name?:"未配置")+"    /    视觉  "+(cfg.active(true)?.name?:"未配置"),14,sub)
            setting("允许发送主动提交的问题","consent",false,"模型服务商可能保留内容。视觉模式发送图片，离线 OCR 模式只发送文字。")
            button("管理模型",true){show("模型")}
            button("独立问答"){ai.open()}
        }
        card("偏好设置"){
            listOf("键盘","悬浮球","截图识别","答案处理","隐私与诊断").forEach { name->
                label(name+"     ›",16,ink).apply {
                    gravity=Gravity.CENTER_VERTICAL;minimumHeight=dp(48)
                    setOnClickListener {show(name)}
                }
            }
        }
    }
    private fun bubble(){
        card("全局入口"){
            label("悬浮球保持可见，需要悬浮窗权限。点击常驻通知即可关闭。",14,sub)
            button("授予悬浮窗权限"){ startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName"))) }
            button("开启悬浮球",true){
                if(!Settings.canDrawOverlays(this@MainActivity))notice("请先授权悬浮窗")
                else {
                    if(checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),81)
                    runCatching {startForegroundService(Intent(this@MainActivity,BubbleService::class.java))}.onFailure {notice("无法启动，请检查系统权限")}
                }
            }
            button("关闭悬浮球"){stopService(Intent(this@MainActivity,BubbleService::class.java))}
        }
        card("手势与外观"){
            val actions=listOf("提问","剪贴板","截图","最近回答","复制","关闭")
            select("单击",actions,cfg["tap","提问"],"tap")
            select("双击",actions,cfg["double","剪贴板"],"double")
            select("长按",actions,cfg["long","截图"],"long")
            slider("大小","size",36,72,48," dp");slider("不透明度","opacity",25,100,90,"%")
            label("拖动后自动贴边。请求中长按取消，答案出现时轻点查看完整解析。",14,sub)
        }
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
            label("测试页无需密钥，仅在本机预览。会结束现有多图会话。",14,sub)
        }
        card("提交内容"){
            setting("离线识别后只发送文字","ocr",true,"关闭后，图片将直接发送给视觉模型。")
            setting("多图模式","multi",false,"预览时选「再截一张」返回原应用，再次触发截图继续添加。请在 60 秒内操作。")
            setting("单图跳过预览直接提交","direct",false,"仅适用于单图。开启后全屏内容将按当前识别方式提交。")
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
            label("GPL-3.0-or-later  ·  Vertick / Trime / librime / Rime-Ice / Tesseract / Shizuku API / OkHttp",13,sub)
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
