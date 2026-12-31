import {limits} from "./spec.js";
export function classify(input,scenes){
 const s=input.toLowerCase().replace(/[أإآ]/g,'ا').replace(/[ً-ْ]/g,'').replace(/[٠-٩]/g,d=>d.charCodeAt(0)-1632).replace(/٫/g,'.');
 const id=[/عدس|بؤر|lens/,/اوم|مقاومة كهرب|مقاومه كهرب|دارة كهرب|داره كهرب|دائرة كهرب|فولت|ohm/,/انكسار|انعكاس كلي|سنيل|snell/,/مقذوف|قذف|projectile/,/بندول|نواس|pendulum/,/موج|تردد|wave/].findIndex(re=>re.test(s));
 if(id<0)return /طاقة حرك|سرعة منتظمة|مسافة|حركة منتظمة|كثافة|مستطيل|نيوتن|تسارع/.test(s)?'classic':null;
 const spec={...scenes[id]},bounds=limits[spec.scene];
 const args=[['(?:الجسم|الجسم يبعد|جسم|بعد الجسم|الجسم على بعد)','(?:بؤري|بؤرة|بؤرته|بؤرتها)'],['فولت|v','اوم|Ω|ohm'],['درجة|°','(?:معامل الانكسار|معامل انكسار|معامله)'],['متر بالثانية|م/ث|m/s','درجة|°'],['متر|m','(?:الجاذبية|الجاذبيه|جاذبية)'],['هرتز|hz','متر|m']][id];
 for(let i=0;i<2;i++){
  const prefix=id===0||((id===2||id===4)&&i===1);
  const number='(-?[0-9]+(?:[.][0-9]+)?)';
  const m=s.match(new RegExp(prefix?args[i]+'[^0-9-]{0,20}'+number:number+'\\s*(?:'+args[i]+')(?![a-z])','i'));
  if(m){let val=Number(m[1]);if(val<bounds[i*2]||val>bounds[i*2+1])throw Error('القيمة '+val+' خارج نطاق المشهد من '+bounds[i*2]+' إلى '+bounds[i*2+1]);spec[i?'b':'a']=val}
 }
 return spec
}
