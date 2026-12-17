const test = require('node:test');
const assert = require('node:assert/strict');
const {read} = require('../graph-math');
const B = require('../geometry');
const close = (actual, expected) => assert.ok(Math.abs(actual-expected)<1e-5, String(actual));

test('typeset powers, products, functions and fractions preserve their meaning',()=>{
  assert.equal(read('x\\cos\\left(x\\right)',false,true),'x*cos(x)');
  assert.equal(read('xy',false,true),'x*y');
  assert.equal(read('x^{12}',true),'x¹²');
  close(B.equation(read('x^{2^{4}}'))(2),65536);
  close(B.equation(read('\\frac{x}{\\frac{1}{2}}'))(3),6);
  close(B.equation(read('\\sqrt{x}+\\pi'))(4),2+Math.PI);
  assert.throws(()=>read('\\placeholder{}'));
});
test('integrals bind their differential locally and keep the outer variable',()=>{
  const expr=read('\\int_{0}^{x}t^{2}\\,\\mathrm{d}t');
  close(B.equation(expr)(3),9);
  close(B.equation('int(x,0,x,x^2)+x')(3),12);
  close(B.equation('int(t,2,0,t)')(0),-2);
  assert.ok(Number.isNaN(B.equation('int(t,-1,1,1/t)')(0)));
  assert.throws(()=>B.equation('int(t,0,1,int(x,0,1,x))'));
});
test('integrals accept the differential forms produced by the equation editor',()=>{
  const differentials=['dx','\\mathrm{dx}','\\mathrm{d}\\mathrm{x}','\\mathrm{d}{x}',
    '\\operatorname{dx}','\\differentialD x','ⅆx'];
  for(const differential of differentials){
    const latex='\\int_1^3x^2\\,'+differential;
    close(B.equation(read(latex))(0),26/3);
    assert.equal(read(latex,true),'∫[1, 3] x² dx');
    assert.equal(read(latex,false,true),'defint(x^(2),1,3,x)');
  }
  assert.throws(()=>read('\\int_1^3x^2'),/differential/);
});
test('calculus measures enclosed area, disks, washers and differentiability',()=>{
  const options={a:0,b:1,xmin:-3,xmax:3,ymin:-3,ymax:3};
  const frame=B.graph(options).find(item=>item.type==='rectangle');
  const get=details=>B.calculus({...options,...details},frame);
  assert.match(get({kind:'area',expression:'x',boundary:'x^2'}).title,/0\.166667/);
  assert.match(get({kind:'volume',expression:'sqrt(4-x^2)',a:-2,b:2}).title,/33\.5103/);
  assert.match(get({kind:'volume',expression:'2',boundary:'1'}).title,/9\.42478/);
  assert.match(get({kind:'volume',expression:'2',boundary:'-1'}).title,/12\.5664/);
  assert.match(get({kind:'tangent',expression:'sin(x)'}).title,/≈ 1$/);
  assert.throws(()=>get({kind:'tangent',expression:'abs(x)'}));
});
test('symbolic templates carry variables, bounds and matrix entries to the engine',()=>{
  const cas=latex=>read(latex,false,true);
  assert.equal(cas('\\sum_{k=1}^{5}k^2'),'sum(k^(2),k,1,5)');
  assert.equal(cas('\\lim_{x\\to0}\\frac{\\sin(x)}{x}'),'limit(((sin(x))/(x)),x,0)');
  assert.equal(cas('\\frac{\\partial}{\\partial x}xy'),'diff(x*y,x)');
  assert.equal(cas('\\begin{bmatrix}1&2\\\\3&4\\end{bmatrix}'),'matrix([1,2],[3,4])');
});
