import test from 'node:test';
import assert from 'node:assert/strict';
import {parseSpec,limits} from '../public/spec.js';
import {buildExperiment} from '../public/experiment.js';
import {readFileSync} from 'node:fs';
const engine=readFileSync('public/atlas.txt','utf8');
for(const [scene,[a,max,b,high]] of Object.entries(limits))test(scene,()=>{
 const s={scene,a,b,title:'عنوان',goal:'سؤال'};
 const read=x=>parseSpec(JSON.stringify({...s,...x}));
 assert.deepEqual(read({}),s);read({a:max,b:high});
 for(const x of [{a:a-1},{b:high+1},{scene:'constructor'},{a:null},{title:'</script>'},{expr:'1/0'}])assert.throws(()=>read(x));
 assert.ok(buildExperiment(engine.replace('__SPEC__',JSON.stringify(s))).includes('Content-Security-Policy'));
});
