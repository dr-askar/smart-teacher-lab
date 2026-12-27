package org.askar.teacherlab;
import org.json.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;
class StudioCheck extends Accounts{
    int calls;
    static void ok(boolean b){if(!b)throw new AssertionError();}
    @Override String call(String url,String key,String body,boolean stream)throws Exception{
        ok(key.equals("fake-test-only-no-credentials")&&!url.contains(key));
        if(body==null){ok(url.equals(GBASE+"models/"+FLASH));return new JSONObject().put("name","models/"+FLASH).toString();}
        calls++;
        JSONObject r=new JSONObject(body);
        ok(url.equals(GBASE+"interactions")&&!r.getBoolean("store")&&!body.contains(key)&&r.getString("model").equals(FLASH));
        return "{\"status\":\"completed\",\"steps\":[{\"type\":\"thought\"},{\"type\":\"model_output\",\"content\":[{\"type\":\"text\",\"text\":\"one\"},{\"type\":\"text\",\"text\":\"two\"}]}]}";
    }
    public static void main(String[] args)throws Exception{
        StudioCheck api=new StudioCheck();
        JSONObject t=new JSONObject().put("service",GEM).put("secret","fake-test-only-no-credentials");
        api.check(t);ok(api.generate(t,"lesson","test").equals("onetwo")&&api.calls==1);
        Studio h=new Studio();h.changed("A");h.changed("B");
        ok(h.move("C",true).equals("B")&&h.move("B",false).equals("C"));
        h.move("C",true);h.changed("B");ok(h.future.isEmpty());
        String raw=new String(Files.readAllBytes(Paths.get("assets/curve.html")),UTF_8);
        String page=Studio.page("```html\n"+raw+"\n```");
        ok(page.contains(Studio.POLICY)&&page.indexOf("<html")==page.lastIndexOf("<html"));
        try{Studio.page(raw.replace("</html>",""));throw new AssertionError();}catch(Notice expected){}
        if(args.length>0)Files.write(Paths.get(args[0]),page.getBytes(UTF_8));
        System.out.println("PASS: Gemini mock, single call, undo/redo, full HTML and truncation");
    }
}
