package org.askar.teacherlab;

import java.io.*;
import java.net.*;
import java.util.*;
import java.security.*;
import java.security.spec.RSAPublicKeySpec;
import java.math.BigInteger;
import org.json.*;
import static java.nio.charset.StandardCharsets.UTF_8;

class Accounts {
    static final String AUTH="https://auth.openai.com", API="https://api.openai.com/v1",
        OR="https://openrouter.ai/api/v1", TOKEN=AUTH+"/api/accounts/oauth/token";
    static final String DIRECT="chatgpt.tokens.use.direct";
    static String b64(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    static byte[] decode(String s){return Base64.getUrlDecoder().decode(s);}
    static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return b64(b);}
    static String form(String... args)throws Exception{
        StringJoiner j=new StringJoiner("&");
        for(int i=0;i<args.length;i+=2)j.add(args[i]+"="+URLEncoder.encode(args[i+1],"UTF-8"));
        return j.toString();
    }
    static void require(boolean valid)throws IOException{if(!valid)throw new IOException("invalid response");}
    static class Notice extends IOException {private static final long serialVersionUID=1L;Notice(String s){super(s);}}
    static String read(InputStream is)throws IOException{
        try(InputStream in=is;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){require(out.size()+n<4000000);out.write(buf,0,n);}
            return out.toString("UTF-8");
        }
    }
    volatile HttpURLConnection live;
    /** Thread.interrupt() does not unblock a socket read; disconnect() does. */
    void abort(){HttpURLConnection c=live;if(c!=null)new Thread(c::disconnect).start();}
    String call(String url,String bearer,String body,boolean stream)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(110000);
        c.setUseCaches(false);live=c;
        try{
            if(url.startsWith(GBASE))c.setRequestProperty("x-goog-api-key",bearer);
            else if(bearer!=null)c.setRequestProperty("Authorization","Bearer "+bearer);
            if(body!=null){
                c.setDoOutput(true);c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type",body.startsWith("{")?"application/json":"application/x-www-form-urlencoded");
                byte[] bytes=body.getBytes(UTF_8);c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            int status=c.getResponseCode();
            if(status==429||status==400||status==403){
                String why="";
                if(c.getErrorStream()!=null)try{why=read(c.getErrorStream()).toLowerCase(Locale.ROOT);}catch(IOException ignored){}
                if(why.contains("free-models-per-day")||why.contains("per_day"))throw new Notice("انتهت الحصة اليومية. تغيير النموذج على الحساب نفسه لن يجدّدها.");
                if(why.contains("api_key_invalid")||why.contains("api key not valid"))throw new Notice("مفتاح Gemini غير صالح. حدّثه من حساباتي.");
                if(why.contains("invalid_grant"))throw new Notice("انتهى تفويض الحساب. أعد الربط من حساباتي.");
                if(why.contains("context_length")||why.contains("too many tokens"))throw new Notice("الطلب أكبر من سعة النموذج. اختصر الوصف أو التعديل.");
            }
            if(status==503)throw new Notice("خدمة التوليد غير متاحة مؤقتاً (503). أعد المحاولة أو اختر خدمة أخرى.");
            if(status==429)throw new Notice("الخدمة مشغولة أو نفدت حصتك. انتظر تجدد الحصة.");
            if(status==403||status==401)throw new Notice("التفويض غير متاح لهذا الحساب. تحقق من الصلاحيات ثم أعد الربط.");
            if(status<200||status>=300){
                throw new Notice("لم تقبل الخدمة الطلب ("+status+"). راجع إعدادات الحساب والنموذج.");
            }
            if(url.equals(OR+"/chat/completions")&&String.valueOf(c.getContentType()).contains("text/event-stream"))
                return routerStream(new BufferedReader(new InputStreamReader(c.getInputStream(),UTF_8)));
            if(stream)return parseStream(new BufferedReader(new InputStreamReader(c.getInputStream(),UTF_8)));
            return read(c.getInputStream());
        } finally {c.disconnect();}
    }
    static String routerStream(BufferedReader r)throws Exception{
        String line,model="",finish="";
        StringBuilder text=new StringBuilder();
        while((line=r.readLine())!=null){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(!line.startsWith("data:"))continue;
            String value=line.substring(5).trim();
            if(value.isEmpty())continue;
            if(value.equals("[DONE]"))break;
            JSONObject evt=new JSONObject(value);
            if(evt.has("error"))throw new Notice("انقطع التوليد لدى OpenRouter.");
            if(model.isEmpty())model=evt.optString("model","");
            JSONArray arr=evt.optJSONArray("choices");
            if(arr==null||arr.length()==0)continue;
            JSONObject ch=arr.getJSONObject(0),part=ch.optJSONObject("delta");
            if(part!=null&&!part.isNull("content"))text.append(part.optString("content",""));
            if(text.length()>120000)throw new Notice("التجربة كبيرة جداً.");
            if(!ch.isNull("finish_reason")){finish=ch.getString("finish_reason");break;}
        }
        if(!"stop".equals(finish)&&!"length".equals(finish))throw new Notice("انقطع البث قبل اكتمال التجربة.");
        JSONObject ch=new JSONObject().put("message",new JSONObject().put("content",text.toString())).put("finish_reason",finish);
        return new JSONObject().put("model",model).put("choices",new JSONArray().put(ch)).toString();
    }
    static String parts(JSONArray parts)throws JSONException{
        StringBuilder text=new StringBuilder();
        for(int i=0;parts!=null&&i<parts.length();i++){
            JSONObject p=parts.optJSONObject(i);
            if(p==null||p.optBoolean("thought"))continue;
            String type=p.optString("type","text");
            if(type.equals("text")||type.equals("output_text"))text.append(p.optString("text",""));
        }
        return text.toString();
    }
    static String parseStream(BufferedReader r)throws Exception{
        StringBuilder text=new StringBuilder();String line;int total=0;
        while((line=r.readLine())!=null){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            require((total+=line.length())<5000000);
            if(!line.startsWith("data:"))continue;
            String value=line.substring(5).trim();
            if(value.isEmpty())continue;
            if(value.equals("[DONE]"))break;
            JSONObject evt=new JSONObject(value);
            String type=evt.optString("type");
            if(type.equals("response.output_text.delta"))text.append(evt.optString("delta",""));
            if(type.equals("response.output_text.done")&&text.length()==0)text.append(evt.optString("text",""));
            if(type.equals("response.completed")){
                if(text.length()>0)return text.toString();
                JSONObject response=evt.optJSONObject("response");
                JSONArray output=response==null?null:response.optJSONArray("output");
                for(int i=0;output!=null&&i<output.length();i++){
                    JSONObject item=output.getJSONObject(i);
                    if("message".equals(item.optString("type")))text.append(parts(item.optJSONArray("content")));
                }
                if(text.length()>0)return text.toString();
                throw new Notice("اكتمل رد ChatGPT بلا محتوى نصي.");
            }
            if(type.equals("response.failed")||type.equals("error")){
                String err=value.toLowerCase(Locale.ROOT);
                if(err.contains("limit")||err.contains("quota"))throw new Notice("بلغ الحساب حد الاستخدام المتاح في ChatGPT.");
                if(err.contains("auth")||err.contains("expired"))throw new Notice("أعد تفويض ChatGPT من حساباتي.");
                throw new Notice("أوقف ChatGPT التوليد قبل اكتمال الرد.");
            }
            if(type.equals("response.incomplete"))break;
        }
        throw new Notice("انقطع رد ChatGPT قبل اكتماله. حاول مجدداً.");
    }
    static class Flow implements AutoCloseable{
        final String state=random(),nonce=random(),verifier=random(),redirect,link;
        final ServerSocket socket;
        final boolean chat;
        final JSONObject old;
        Flow(boolean chat,String host,JSONObject old)throws Exception{
            this.chat=chat;this.old=old;
            socket=new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"));
            redirect=(chat?"http://127.0.0.1:":"http://localhost:")+socket.getLocalPort()+"/auth/callback";
            String challenge=b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(UTF_8)));
            String common=form("code_challenge",challenge,"code_challenge_method","S256","state",state);
            if(chat){
                link=AUTH+"/api/accounts/authorize?"+common+"&"+form("nonce",nonce,"response_type","code","resource",API,
                    "scope","openid profile email offline_access resource.invoke "+DIRECT,"redirect_uri",redirect,
                    "ext_agent_host_id",host,"client_id",old==null?"dynamic_agent_client":old.getString("client_id"))
                    +"&"+(old==null?form("agent_name_hint","Smart Teacher Lab"):form("id_token_hint",old.getString("id_token")));
            }else link="https://openrouter.ai/auth?"+common+"&"+form("callback_url",redirect,"expiration","7-days","key_label","Smart Teacher Lab Android");
        }
        public void close()throws IOException{socket.close();}
        Map<String,String> waitCode()throws Exception{
            long deadline=System.nanoTime()+180000000000L;
            while(System.nanoTime()<deadline){
                socket.setSoTimeout((int)Math.max(1,(deadline-System.nanoTime())/1000000));
                try(Socket client=socket.accept()){
                    client.setSoTimeout(2500);
                    InputStream input=client.getInputStream();
                    StringBuilder first=new StringBuilder();
                    for(int i=0;i<8192;i++){int b=input.read();if(b==-1||b==13||b==10)break;first.append((char)b);}
                    String[] parts=first.toString().split(" ");
                    if(parts.length<2||!parts[0].equals("GET")||!parts[1].startsWith("/auth/callback?"))continue;
                    Map<String,String> params=new HashMap<>();
                    for(String pair:parts[1].split("\\?",2)[1].split("&")){
                        String[] kv=pair.split("=",2);
                        if(kv.length==2)params.put(kv[0],URLDecoder.decode(kv[1],"UTF-8"));
                    }
                    if(!state.equals(params.get("state")))continue;
                    String page="HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n<meta name=viewport content='width=device-width'><h2 dir=rtl>ارجع إلى تطبيق مختبر المعلم الذكي لمتابعة الربط.</h2>";
                    client.getOutputStream().write(page.getBytes(UTF_8));
                    if(params.containsKey("error")||!params.containsKey("code"))throw new Notice("لم تمنح الحساب إذن الربط.");
                    return params;
                }catch(IllegalArgumentException ignored){}
            }
            throw new SocketTimeoutException();
        }
    }
    JSONObject verify(String jwt,String client,String nonce)throws Exception{
        String[] parts=jwt.split("\\.",-1);require(parts.length==3);
        JSONObject h=new JSONObject(new String(decode(parts[0]),UTF_8));
        require("RS256".equals(h.getString("alg")));
        JSONArray keys=new JSONObject(call(AUTH+"/.well-known/jwks.json",null,null,false)).getJSONArray("keys");
        boolean ok=false;
        for(int i=0;i<keys.length();i++){
            JSONObject k=keys.getJSONObject(i);
            if(!h.getString("kid").equals(k.optString("kid"))||!"RSA".equals(k.optString("kty")))continue;
            Signature sig=Signature.getInstance("SHA256withRSA");
            sig.initVerify(KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(new BigInteger(1,decode(k.getString("n"))),new BigInteger(1,decode(k.getString("e"))))));
            sig.update((parts[0]+"."+parts[1]).getBytes(UTF_8));ok=sig.verify(decode(parts[2]));break;
        }
        require(ok);
        JSONObject p=new JSONObject(new String(decode(parts[1]),UTF_8));
        Object aud=p.get("aud");
        boolean match=client.equals(aud);
        if(aud instanceof JSONArray){
            JSONArray list=(JSONArray)aud;
            for(int i=0;i<list.length();i++)if(client.equals(list.getString(i)))match=true;
            if(list.length()>1)require(client.equals(p.getString("azp")));
        }
        require(match&&AUTH.equals(p.getString("iss"))&&p.getLong("exp")>System.currentTimeMillis()/1000
            &&nonce.equals(p.getString("nonce"))&&!p.getString("sub").isEmpty());
        return p;
    }
    JSONObject exchange(Flow f,Map<String,String> params)throws Exception{
        require(f.state.equals(params.get("state")));
        String code=params.get("code");
        if(!f.chat){
            JSONObject req=new JSONObject().put("code",code).put("code_verifier",f.verifier).put("code_challenge_method","S256");
            String key=new JSONObject(call(OR+"/auth/keys",null,req.toString(),false)).getString("key");
            require(!key.isEmpty());return new JSONObject().put("key",key);
        }
        String id=f.old==null?params.get("client_id"):f.old.getString("client_id");
        require(id!=null&&!id.isEmpty()&&!id.equals("dynamic_agent_client")&&id.equals(params.getOrDefault("client_id",id)));
        JSONObject t=new JSONObject(call(TOKEN,null,form("code",code,"grant_type","authorization_code",
            "client_id",id,"code_verifier",f.verifier,"redirect_uri",f.redirect,"resource",API),false));
        JSONObject identity=verify(t.getString("id_token"),id,f.nonce);
        if(f.old!=null)require(f.old.getString("sub").equals(identity.getString("sub")));
        t.put("client_id",id).put("sub",identity.getString("sub"));
        return checked(t);
    }
    JSONObject checked(JSONObject t)throws Exception{
        if(!Arrays.asList(t.optString("scope").split(" ")).contains(DIRECT))throw new Notice("تم تسجيل الدخول دون إذن استخدام الاشتراك. فعّل الإذن عند الربط.");
        require(!t.getString("access_token").isEmpty());
        return t.put("expiry",System.currentTimeMillis()+1000L*t.getLong("expires_in"));
    }
    JSONObject refresh(JSONObject t)throws Exception{
        JSONObject n=new JSONObject(call(TOKEN,null,form("grant_type","refresh_token","client_id",t.getString("client_id"),
            "resource",API,"refresh_token",t.getString("refresh_token")),false));
        for(String key:new String[]{"scope","id_token","refresh_token","client_id","sub"})if(!n.has(key))n.put(key,t.get(key));
        return checked(n);
    }
    void revoke(JSONObject t)throws Exception{
        if(!t.has("refresh_token"))return;
        String endpoint=new JSONObject(call(AUTH+"/.well-known/openid-configuration",null,null,false)).getString("revocation_endpoint");
        require(endpoint.startsWith(AUTH+"/"));
        call(endpoint,null,form("token",t.getString("refresh_token"),"token_type_hint","refresh_token","client_id",t.getString("client_id")),false);
    }
    static final String GROQ="Groq", CF="Cloudflare", MUSE="meta-models/muse-spark-open", GPT="openai/gpt-oss-120b";
    static final String GROQ_BASE="https://api.groq.com/openai/v1", CF_BASE="https://api.cloudflare.com/client/v4";
    static String next(String current,List<String> linked){
        if(linked.isEmpty())return "";
        return linked.get((linked.indexOf(current)+1)%linked.size());
    }
    static String account(JSONObject t)throws Exception{
        String id=t.optString("account");
        if(!id.matches("[0-9a-fA-F]{32}"))throw new Notice("تحقق من معرّف حساب Cloudflare. يتألف من 32 خانة.");
        return id;
    }
    static final String GEM="Gemini",FLASH="gemini-3.8-flash",GBASE="https://generativelanguage.googleapis.com/v1beta/";
    String gemini(JSONObject t,String instructions,String idea)throws Exception{
        JSONObject req=new JSONObject().put("model",FLASH).put("input",idea)
            .put("system_instruction",instructions).put("store",false);
        JSONObject data=new JSONObject(call(GBASE+"interactions",t.getString("secret"),req.toString(),false));
        if(!"completed".equals(data.optString("status","completed")))
            throw new Notice("لم يكتمل رد Gemini. لم تُرسل محاولة إضافية.");
        JSONArray steps=data.optJSONArray("steps");
        StringBuilder text=new StringBuilder();
        for(int i=0;steps!=null&&i<steps.length();i++){
            JSONObject step=steps.getJSONObject(i);
            if(!"model_output".equals(step.optString("type")))continue;
            JSONArray parts=step.getJSONArray("content");
            for(int j=0;j<parts.length();j++){
                JSONObject part=parts.getJSONObject(j);
                if("text".equals(part.optString("type")))text.append(part.optString("text"));
            }
        }
        if(text.length()==0)text.append(parts(data.optJSONArray("outputs")));
        if(text.length()==0)text.append(data.optString("output_text",""));
        if(text.length()==0)throw new Notice("لم يصل نص من Gemini. تحقق من وصف الدرس وحصة الحساب.");
        return text.toString();
    }
    void check(JSONObject t)throws Exception{
        String key=t.optString("secret");
        if(!key.matches("[!-~]{16,512}"))throw new Notice("تحقق من الرمز الشخصي وأزل أي فراغات.");
        if(GEM.equals(t.optString("service"))){
            JSONObject info=new JSONObject(call(GBASE+"models/"+FLASH,key,null,false));
            if(!("models/"+FLASH).equals(info.optString("name")))throw new Notice("النموذج غير متاح لهذا المفتاح.");
        }else if(CF.equals(t.optString("service"))){
            account(t);
            JSONObject r=new JSONObject(call(CF_BASE+"/user/tokens/verify",key,null,false));
            if(!r.optBoolean("success")||!"active".equals(r.getJSONObject("result").optString("status")))
                throw new Notice("رمز Cloudflare غير نشط.");
        }else{
            require(GROQ.equals(t.getString("service")));
            String model=t.getString("model");
            require(GPT.equals(model)||MUSE.equals(model));
            JSONArray models=new JSONObject(call(GROQ_BASE+"/models",key,null,false)).getJSONArray("data");
            for(int i=0;i<models.length();i++)if(model.equals(models.getJSONObject(i).optString("id")))return;
            throw new Notice("هذا النموذج غير ظاهر في حساب Groq. جرّب نموذجاً آخر.");
        }
    }
    String direct(JSONObject t,String instructions,String idea)throws Exception{
        boolean cf=CF.equals(t.getString("service"));
        require(cf||GROQ.equals(t.getString("service")));
        String model=cf?"@cf/"+GPT:t.getString("model");
        require(cf||GPT.equals(model)||MUSE.equals(model));
        String endpoint=cf?CF_BASE+"/accounts/"+account(t)+"/ai/v1/chat/completions":GROQ_BASE+"/chat/completions";
        JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",instructions))
                .put(new JSONObject().put("role","user").put("content",idea));
        JSONObject req=new JSONObject().put("model",model).put("messages",messages).put("stream",false)
                .put(cf?"max_tokens":"max_completion_tokens",cf?8000:6000);
        if(!cf&&GPT.equals(model))req.put("reasoning_effort","low").put("include_reasoning",false);
        JSONObject data=new JSONObject(call(endpoint,t.getString("secret"),req.toString(),false));
        if(data.optJSONObject("result")!=null)data=data.getJSONObject("result");
        if(data.has("response"))return data.getString("response");
        JSONObject choice=data.getJSONArray("choices").getJSONObject(0);
        if("length".equals(choice.optString("finish_reason")))throw new Notice("وصل كود غير مكتمل. اختصر فكرة الدرس.");
        return choice.getJSONObject("message").getString("content");
    }
    String generate(JSONObject token,String instructions,String idea)throws Exception{
        return generate(token,instructions,idea,0);
    }
    String generate(JSONObject token,String instructions,String idea,int pick)throws Exception{
        if(GEM.equals(token.optString("service")))return gemini(token,instructions,idea);
        if(token.has("service"))return direct(token,instructions,idea);
        JSONObject user=new JSONObject().put("role","user").put("content",idea);
        if(token.has("key")){
            JSONArray messages=new JSONArray().put(new JSONObject().put("role","system").put("content",instructions)).put(user);
            JSONArray candidates=new JSONArray().put(Lesson.FREE[pick]).put(Lesson.FREE[(pick+1)%Lesson.FREE.length]).put("openrouter/free");
            JSONObject route=new JSONObject().put("allow_fallbacks",true).put("max_price",new JSONObject().put("prompt",0).put("completion",0));
            JSONObject req=new JSONObject().put("models",candidates).put("stream",true).put("reasoning",new JSONObject().put("effort","low").put("exclude",true)).put("provider",route).put("messages",messages).put("max_tokens",8000);
            if(instructions.startsWith("Return ONLY JSON "))req.put("stream",false).put("reasoning",new JSONObject().put("effort","none").put("exclude",true)).put("max_tokens",4096).put("response_format",new JSONObject().put("type","json_object"));
            JSONObject response=new JSONObject(call(OR+"/chat/completions",token.getString("key"),req.toString(),false));
            if(response.has("error"))throw new Notice("تعذّر توفير نموذج مجاني. تحقق من حصة OpenRouter.");
            JSONObject choice=response.getJSONArray("choices").getJSONObject(0);
            if("length".equals(choice.optString("finish_reason")))throw new Notice("انتهت مساحة الرد قبل اكتمال التجربة.");
            Object body=choice.getJSONObject("message").opt("content");
            String result=body instanceof JSONArray?parts((JSONArray)body):body instanceof String?(String)body:"";
            if(result.trim().isEmpty())throw new Notice("لم يُرجع OpenRouter محتوى نصياً. جرّب نموذجاً آخر.");
            token.put("served",response.optString("model",""));
            return result;
        }
        String access=token.getString("access_token");
        JSONObject list=new JSONObject(call(API+"/models",access,null,false));
        JSONArray models=list.optJSONArray("models");
        if(models==null)throw new Notice("لم تصل قائمة نماذج اشتراك ChatGPT. جدّد التفويض من حساباتي.");
        for(int i=0;i<models.length();i++){
            JSONObject model=models.getJSONObject(i);
            if(!"list".equals(model.optString("visibility")))continue;
            JSONObject body=new JSONObject().put("model",model.getString("slug")).put("instructions",instructions)
                .put("input",new JSONArray().put(user)).put("stream",true).put("store",false);
            return call(API+"/responses",access,body.toString(),true);
        }
        throw new Notice("لا يوجد نموذج متاح لهذا الحساب.");
    }
}
