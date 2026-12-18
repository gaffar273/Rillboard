// Exercise the actual offline workers with the scripts packaged by Gradle.
const fs = require('node:fs')
const vm = require('node:vm')
const assert = require('node:assert/strict')
const test = require('node:test')
require('../vendor/nerdamer/worker-source.js')
const source = fs.readFileSync(__dirname+'/app/src/main/assets/calculator.html','utf8').split('<script>')[1].split('</script>')[0]
const geometry = ['shapes','india-boundary','geometry'].map(name=>fs.readFileSync(__dirname+'/../'+name+'.js','utf8')).join('\n;')

function worker(code,func) {
    let result
    const env={ self:{postMessage(value){result=value}} }
    vm.runInNewContext(code+';'+source+';'+func+'()',env)
    return data=>{
        result=null
        env.self.onmessage({data})
        assert.ok(result)
        return result
    }
}

test('symbolic results and input errors',()=>{
    const calc=worker(globalThis.RillboardCASSource,'compute')
    const run=(op,expression)=>calc({op,expression,variable:'x',from:'0',to:'1'})
    assert.equal(run('factor','x^2-1').text,'(-1+x)*(1+x)')
    assert.equal(run('diff','x^3').text,'3*x^2')
    assert.equal(run('defint','x^2').text,'1/3')
    assert.equal(run('determinant','matrix([1,2],[3,4])').text,'-2')
    assert.ok(run('factor','@').error)
})

test('implicit, polar and parametric curves',()=>{
    const plot=worker(geometry,'plotWorker')
    for (const [mode,expression] of Object.entries({implicit:'x^2+y^2=16',polar:'4*cos(3*t)',parametric:'4*cos(t); 2*sin(t)'})){
        const result=plot({mode,expression,kind:'none'})
        assert.ok(result.elements?.some(e=>e.plotCurve),result.error)
    }
})

test('area, tangent, volume and bad ranges',()=>{
    const plot=worker(geometry,'plotWorker')
    const args={mode:'cartesian',expression:'x^2',xmin:-5,xmax:5,ymin:-5,ymax:5,a:0,b:2}
    for(const [kind,label] of Object.entries({area:'Area ≈ 2.66667',volume:'Volume ≈ 20.1062',tangent:'Slope ≈ 0'})) {
        const result=plot({...args,kind})
        assert.ok(result.elements?.some(e=>e.text?.startsWith(label)),result.error||label)
    }
    assert.ok(plot({...args,kind:'volume',b:-1}).error)
})
