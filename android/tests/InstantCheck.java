package org.askar.teacherlab;
import org.json.*;
import java.nio.file.*;
class InstantCheck{
 static String read(String path)throws Exception{return new String(Files.readAllBytes(Paths.get(path)),"UTF-8");}
 public static void main(String[] args)throws Exception{
    String catalog=read("assets/scenes.json");
    JSONObject s=Instant.scene("دارة بجهد ٢٠ فولت ومقاومة ٤ أوم",catalog);
    if(s.getDouble("a")!=20||s.getDouble("b")!=4)throw new AssertionError();
    if(Instant.scene("قواعد النحو",catalog)!=null)throw new AssertionError();
    Studio.page(read("assets/cycle.txt"));
    Studio.page(read("assets/inquiry.txt").replace("__DATA__","{}"));
    if(args.length>0)Instant.page(read("assets/inquiry.txt"),new JSONObject(read(args[0])).getJSONObject("activity").toString());
    System.out.println("Local scenarios + HTML wrappers OK");
 }
}
