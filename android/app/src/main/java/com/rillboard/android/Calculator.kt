package com.rillboard.android

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.json.JSONObject

// Only bundled scripts run here. The editor, actions and result stay native.
@Composable
fun Calculator(vm: Workspace) {
    val operations=linkedMapOf("Simplify" to "simplify","Factor" to "factor","Expand" to "expand",
        "Derivative" to "diff","Integral" to "integrate","Definite integral" to "defint","Solve" to "solve",
        "Limit" to "limit","Sum" to "sum","Product" to "product","Determinant" to "determinant","Inverse" to "invert")
    var choice by remember { mutableStateOf("Factor") }
    val op=operations.getValue(choice)
    var input by remember { mutableStateOf("x^2-1") }
    var variable by remember { mutableStateOf("x") }
    var low by remember { mutableStateOf("0") }
    var high by remember { mutableStateOf("1") }
    var ready by remember { mutableStateOf(false) }
    val engine=mathEngine { ready=it }
    var busy by remember { mutableStateOf(false) }
    var result by remember(input,choice,variable,low,high) { mutableStateOf("") }
    var error by remember(input,choice,variable,low,high) { mutableStateOf("") }
    LaunchedEffect(busy) {
        if (busy) {
            repeat(80) {
                delay(100)
                if (!busy) return@LaunchedEffect
                engine.evaluateJavascript("window.answer || null") { raw ->
                    if (busy && raw!=null && raw.startsWith("{")) {
                        val data=JSONObject(raw)
                        error=data.optString("error","")
                        result=data.optString("text","")
                        busy=false
                    }
                }
            }
            if (busy) {
                engine.evaluateJavascript("stopCalculation()",null)
                error="Calculation timed out. Try a simpler expression."
                busy=false
            }
        }
    }
    Column {
        if (!busy) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                Pill(choice,R.drawable.ic_menu) { expanded=true }
                DropdownMenu(expanded,{expanded=false}) {
                    for (name in operations.keys) DropdownMenuItem(text={Text(name)},onClick={
                        choice=name
                        expanded=false
                    })
                }
            }
            Field(input,"Expression") { input=it.take(300) }
            if (op in listOf("determinant","invert")) Label("Example  matrix([1,2],[3,4])")
            if (op in listOf("solve","diff","integrate","defint","limit","sum","product"))
                Field(variable,"Variable") { variable=it.take(1) }
            if (op in listOf("defint","limit","sum","product")) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { Field(low,if(op=="limit") "Approaches" else "From") {low=it} }
                    if(op!="limit") Box(Modifier.weight(1f)) { Field(high,"To") {high=it} }
                }
            }
            Done(if (ready) "Calculate" else "Loading calculator…",ready && input.isNotBlank()) {
                val args=JSONObject().put("op",op).put("expression",input).put("variable",variable)
                    .put("from",low).put("to",high)
                error=""
                result=""
                busy=true
                engine.evaluateJavascript("calculate("+args.toString()+")",null)
            }
        } else LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
        if(result.isNotEmpty()) {
            Label(if(op=="solve") "Check candidates against the original domain" else "Result")
            val display=result+if(op=="integrate") " + C" else ""
            SelectionContainer { Text(display) }
            TextButton(onClick={
                val mark=textMark(display,vm.board.camera.world(vm.size*.4f),vm.fontSize,vm.ink)
                vm.addDesign(listOf(mark))
            }) { Text("Insert result as text") }
            if (runCatching { FunctionParser(result).parse() }.isSuccess) {
                TextButton(onClick={vm.graph(); vm.graphInput=result}) {Text("Plot result")}
            }
        }
    }
}

@Composable
private fun mathEngine(loaded: (Boolean)->Unit): WebView {
    val context=LocalContext.current
    val engine=remember {
        WebView(context).apply {
            settings.javaScriptEnabled=true
            settings.allowFileAccess=false
            settings.allowContentAccess=false
            settings.blockNetworkLoads=true
            webViewClient=object: WebViewClient() {
                override fun onPageFinished(view: WebView,url: String) {
                    view.evaluateJavascript("typeof calculate === 'function'") { loaded(it=="true") }
                }
            }
            fun asset(name: String)=context.assets.open(name).bufferedReader().use { it.readText() }
            val page=asset("calculator.html").replace("<script src='worker-source.js'></script>",
                "<script>"+asset("worker-source.js")+"</script>")
            loadDataWithBaseURL("https://rillboard.invalid/",page,"text/html","UTF-8",null)
        }
    }
    DisposableEffect(engine) { onDispose { engine.destroy() } }
    return engine
}

@Composable
fun AdvancedGraph(vm: Workspace) {
    val examples=linkedMapOf("implicit" to "x^2+y^2=16", "polar" to "4*cos(3*t)",
        "parametric" to "4*cos(t); 2*sin(t)", "calculus" to "x^2")
    var mode by remember { mutableStateOf("implicit") }
    var kind by remember { mutableStateOf("area") }
    var equal by remember { mutableStateOf(true) }
    val drafts=remember { mutableStateMapOf<String,String>() }
    val formula=drafts[mode] ?: examples.getValue(mode)
    val values=remember { mutableStateMapOf("xmin" to "-5","xmax" to "5","ymin" to "-5","ymax" to "5",
        "step" to "1","tmin" to "0","tmax" to "6.2831853","a" to "0","b" to "2") }
    val context=LocalContext.current
    val source=remember {
        listOf("shapes.js","india-boundary.js","geometry.js").joinToString("\n;") {
            context.assets.open(it).bufferedReader().use { reader -> reader.readText() }
        }
    }
    var ready by remember {mutableStateOf(false)}
    val engine=mathEngine { ready=it }
    var busy by remember {mutableStateOf(false)}
    var error by remember {mutableStateOf("")}
    var parts by remember {mutableStateOf(emptyList<Mark>())}
    fun invalidate() {parts=emptyList(); error=""}
    LaunchedEffect(busy) {
        if (busy) {
            repeat(80) {
                delay(100)
                if (!busy) return@LaunchedEffect
                engine.evaluateJavascript("window.answer || null") { raw ->
                    if(busy && raw!=null && raw.startsWith("{")) {
                        busy=false
                        try {
                            val data=JSONObject(raw)
                            if (data.has("error")) error=data.getString("error")
                            else parts=DrawingFile.decode(raw).marks
                        } catch (_: Exception) {error="Couldn’t render the result. Try a smaller range."}
                    }
                }
            }
            if(busy) {
                engine.evaluateJavascript("stopCalculation()",null)
                busy=false
                error="Graph calculation timed out."
            }
        }
    }
    if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    for (pair in examples.keys.chunked(2)) Choices(pair,mode) {mode=it;invalidate()}
    val label=when(mode) {
        "implicit" -> "Equation in x and y"
        "parametric" -> "x(t) ; y(t)"
        "polar" -> "Radius as a function of t"
        else -> "Function of x"
    }
    Field(formula,label,true) {drafts[mode]=it.take(500);invalidate()}
    @Composable fun pair(first: String,second: String?,left: String,right: String) {
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Field(values.getValue(first),left) {values[first]=it;invalidate()} }
            if(second!=null) Box(Modifier.weight(1f)) { Field(values.getValue(second),right) {values[second]=it;invalidate()} }
        }
    }
    if(mode=="calculus") {
        Choices(listOf("area","tangent","volume"),kind) {kind=it;invalidate()}
        if(kind!="tangent") Label("A second line sets the other boundary. Volume rotates around the x-axis.")
        pair("a",if(kind=="tangent") null else "b",if(kind=="tangent") "At x" else "From x","To x")
    }
    if(mode=="polar" || mode=="parametric") pair("tmin","tmax","Start t","End t")
    pair("xmin","xmax","X min","X max")
    pair("ymin","ymax","Y min","Y max")
    pair("step",null,"Grid spacing","")
    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
        Checkbox(equal,{equal=it;invalidate()})
        Text("Equal scale on both axes")
    }
    if (parts.isNotEmpty()) {
        DesignPreview(parts,220)
        Done("Insert editable marks") {vm.insertDesign(Board(marks=parts))}
    } else {
        if (error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
        Done("Preview graph",ready) {
            val args=JSONObject().put("mode",if(mode=="calculus") "cartesian" else mode)
                .put("kind",if(mode=="calculus") kind else "none").put("equalScale",equal)
                .put("expression",formula)
            for ((key,value) in values) {
                if (key.startsWith("t") && mode!="polar" && mode!="parametric") continue
                if ((key=="a" || key=="b") && (mode!="calculus" || key=="b" && kind=="tangent")) continue
                val number=value.toDoubleOrNull()
                if (number==null || !number.isFinite()) {
                    error="Check the number for $key."
                    return@Done
                }
                args.put(key,number)
            }
            busy=true
            engine.evaluateJavascript("sample("+args+","+JSONObject.quote(source)+")",null)
        }
    }
}
