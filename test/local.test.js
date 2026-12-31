import test from 'node:test';
import assert from 'node:assert/strict';
import {classify} from '../public/match.js';
import {activity} from '../public/spec.js';
import {readFileSync} from 'node:fs';
import {buildExperiment} from '../public/experiment.js';
const scenes=JSON.parse(readFileSync('public/scenes.json'));
for(const [text,scene,a,b] of [['مقاومة ٤ أوم و ٢٠ فولت','ohm',20,4],['عدسة بعدها البؤري ٧ سم والجسم على بعد ٢١ سم','lens',21,7],['موجة بتردد ٣ هرتز بطول ٥ متر','wave',3,5],['بندول طوله ٣ متر','pendulum',3,9.81],['انكسار بزاوية 45 درجة','snell',45,1.5],['مقذوف 12 م/ث 25 درجة','projectile',12,25]])test(text,()=>{
 const s=classify(text,scenes);assert.deepEqual([s.scene,s.a,s.b],[scene,a,b])
});
test('unknown, invalid, unsafe',()=>{
 assert.equal(classify('محاكمة النحو',scenes),null);
 assert.throws(()=>classify('مقاومة 0 أوم',scenes));
 assert.throws(()=>activity('{"trials":[]}'));
 assert.ok(buildExperiment(readFileSync('public/inquiry.txt','utf8').replace('__DATA__','{}')));
});
