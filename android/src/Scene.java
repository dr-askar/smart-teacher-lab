package org.askar.teacherlab;
import org.json.*;
final class Scene {
    static JSONObject parse(String raw)throws Accounts.Notice{
        try{
            if(raw.length()>5000)throw new JSONException("size");
            String text=raw.trim().replaceFirst("(?i)^```(?:json)?\\s*","").replaceFirst("\\s*```$","");
            JSONTokener reader=new JSONTokener(text);
            JSONObject s=new JSONObject(reader);
            if(reader.nextClean()!=0)throw new JSONException("suffix");
            if(s.has("unsupported"))throw new Accounts.Notice("الفكرة خارج المشاهد الستة. اختر HTML الحر.");
            if(s.length()!=5||!(s.get("a") instanceof Number)||!(s.get("b") instanceof Number))throw new JSONException("shape");
            for(String key:new String[]{"title","goal"}){
                if(!(s.get(key) instanceof String))throw new JSONException("type");
                String t=s.getString(key);
                if(t.trim().isEmpty()||t.length()>120||t.contains("<")||t.contains(">"))throw new JSONException("text");
            }
            double a=s.getDouble("a"),b=s.getDouble("b");
            boolean ok=false;
            switch(s.getString("scene")){
                case "lens":ok=a>=5&&a<=80&&b>=5&&b<=30;break;
                case "ohm":ok=a>=0&&a<=24&&b>=1&&b<=100;break;
                case "snell":ok=a>=0&&a<=89&&b>=1&&b<=2;break;
                case "projectile":ok=a>=1&&a<=40&&b>=0&&b<=90;break;
                case "wave":ok=a>=.5&&a<=10&&b>=.5&&b<=8;break;
                case "pendulum":ok=a>=.1&&a<=5&&b>=1&&b<=25;break;
            }
            if(ok)return s;
        }catch(JSONException ignored){}
        throw new Accounts.Notice("بيانات غير مكتملة أو خارج حدود المشهد. جرّب وصفاً أوضح أو اختر HTML الحر.");
    }
    static String render(String template,JSONObject spec)throws Exception{
        return Studio.page(template.replace("__SPEC__",spec.toString().replace("<","\\u003c")));
    }
}
