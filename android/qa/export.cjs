const {chromium}=require('playwright'),fs=require('fs'),assert=require('assert');
(async()=>{let browser=await chromium.launch({executablePath:process.env.CHROMIUM,args:[]});
try{let p=await browser.newPage({viewport:{width:360,height:720}});p.on('pageerror',err=>{console.error(err);process.exitCode=1});
const {buildExperiment,standalone}=await import('../../public/experiment.js');
const html=buildExperiment(fs.readFileSync(require('path').join(__dirname,'../assets/atlas.txt'),'utf8').replace('__SPEC__','{}'));
await p.setContent(standalone(html));let f=p.frames()[1];await f.waitForSelector('#val');
for(let [s,val] of Object.entries({lens:'15 cm',ohm:'2 A',projectile:'38.316 m',wave:'3 m/s',pendulum:'2.006 s',snell:'انعكاس كلي'})){
 await f.selectOption('select',s);let got=await f.textContent('#val');console.log(s,got);
 assert.equal(got,val);await f.click('#pin');await f.locator('#a').press('Home');await f.click('#undo');assert.equal(await f.textContent('#val'),val);
 await f.click('#choices button');assert(await f.textContent('#why'));assert(await f.evaluate(()=>document.body.scrollWidth<=innerWidth))
}
}finally{await browser.close()}})()
