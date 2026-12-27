package org.askar.teacherlab;
import org.json.*;
import java.nio.file.*;
import static java.nio.charset.StandardCharsets.UTF_8;
class SceneCheck {
 public static void main(String[] args)throws Exception{
    String template=new String(Files.readAllBytes(Paths.get("assets/atlas.txt")),UTF_8);
    JSONObject s=new JSONObject().put("scene","lens").put("a",30).put("b",10).put("title","العدسة").put("goal","متى تكون الصورة وهمية؟");
    String doc=Scene.render(template, Scene.parse(s.toString()));
    if(!doc.contains("Content-Security-Policy")||doc.contains("__SPEC__"))throw new AssertionError();
    for(String invalid:new String[]{s.toString()+"suffix",s.put("expr","1/0").toString(),"{\"unsupported\":true}","{}"}){
        try{Scene.parse(invalid);throw new AssertionError();}catch(Accounts.Notice ok){}
    }
    System.out.println("Scene validation + Android wrapper OK");
 }
}
