package org.askar.teacherlab;
import org.json.*;
import java.util.*;
import java.util.regex.*;
final class Instant {
 static String clean(String input){
   String s=input.toLowerCase(Locale.ROOT).replaceAll("[أإآ]","ا").replaceAll("[ً-ْ]","").replace('٫','.');
   for(int i=0;i<10;i++)s=s.replace((char)('٠'+i),(char)('0'+i));
   return s;
 }
 static JSONObject scene(String text,String catalog)throws Exception{
   String s=clean(text);
   String[] patterns={"عدس|بؤر|lens","اوم|مقاومة كهرب|دارة كهرب|دائرة كهرب|فولت|ohm","انكسار|انعكاس كلي|سنيل|snell","مقذوف|قذف|projectile","بندول|نواس|pendulum","موج|تردد|wave"};
   String[][] units={{"الجسم|جسم","بؤري|بؤرة|بؤرته|بؤرتها"},{"فولت|v","اوم|Ω|ohm"},{"درجة|°","معامل الانكسار|معامل انكسار|معامله"},{"متر بالثانية|م/ث|m/s","درجة|°"},{"متر|m","الجاذبية|الجاذبيه|جاذبية"},{"هرتز|hz","متر|m"}};
   for(int k=0;k<patterns.length;k++){
     if(!Pattern.compile(patterns[k]).matcher(s).find())continue;
     JSONObject spec=new JSONArray(catalog).getJSONObject(k);
     for(int i=0;i<2;i++){
       boolean prefix=k==0||((k==2||k==4)&&i==1);
       String num="(-?[0-9]+(?:[.][0-9]+)?)",unit="(?:"+units[k][i]+")";
       Matcher m=Pattern.compile(prefix?unit+"[^0-9-]{0,20}"+num:num+"\\s*"+unit+"(?![a-z])",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE).matcher(s);
       if(m.find())spec.put(i==0?"a":"b",Double.parseDouble(m.group(1)));
     }
     return Scene.parse(spec.toString());
   }
   return null;
 }
 static String text(JSONObject obj,String key)throws Exception{
    if(!(obj.get(key) instanceof String))throw new JSONException("field");
    String v=obj.getString(key).trim();
    if(v.isEmpty()||v.length()>300||v.contains("<")||v.contains(">"))throw new JSONException("text");
    return v;
 }
 static String page(String template,String raw)throws Exception{
   try{
    JSONObject src=new JSONObject(raw.trim().replaceFirst("(?i)^```(?:json)?\\s*","").replaceFirst("\\s*```$",""));
    JSONArray trials=src.getJSONArray("trials"),out=new JSONArray();
    if(trials.length()!=3)throw new JSONException("length");
    HashSet<String> seen=new HashSet<>();
    for(int i=0;i<3;i++){
      JSONObject q=trials.getJSONObject(i),clean=new JSONObject();
      for(String key:new String[]{"situation","correct","other","why"})clean.put(key,text(q,key));
      if(!seen.add(clean.getString("situation"))||clean.getString("correct").equals(clean.getString("other")))throw new JSONException("repeat");
      out.put(clean);
    }
    return Studio.page(template.replace("__DATA__",new JSONObject().put("title",text(src,"title")).put("trials",out).toString()));
   }catch(JSONException bad){throw new Accounts.Notice("النشاط ناقص. جرّب وصفاً أقصر أو اختر دفتر القياسات.");}
 }
}
