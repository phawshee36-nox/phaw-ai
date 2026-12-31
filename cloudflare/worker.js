const ALLOWED_ORIGINS = new Set(["https://phaw-ai.onrender.com","https://phaw-ai-v18-production.onrender.com","https://phaw-ai-v18-preview.onrender.com","https://phawshee36-nox.github.io","https://localhost","capacitor://localhost"]);
async function hashSyncKey(key) { const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(key)); return [...new Uint8Array(d)].map(b => b.toString(16).padStart(2,"0")).join(""); }
async function verifyGoogleCredential(credential) {
 if(typeof credential!=="string"||!credential||credential.length>12000) throw new Error("Google credential missing");
 const response=await fetch("https://oauth2.googleapis.com/tokeninfo?id_token="+encodeURIComponent(credential),{headers:{"Accept":"application/json"},signal:AbortSignal.timeout(10000)});
 if(!response.ok) throw new Error("Google token verification failed");
 const token=await response.json();
 const issuerOk=token.iss==="https://accounts.google.com"||token.iss==="accounts.google.com";
 if(token.aud!=="34450054365-i8k8as7it5p62it1t3tm8m7suieda1j6.apps.googleusercontent.com"||!issuerOk||Number(token.exp||0)<=Math.floor(Date.now()/1000)||token.email_verified!=="true"||!token.sub||!token.email) throw new Error("Google account is not valid");
 return token;
}
async function hashGoogleSub(sub) { const d=await crypto.subtle.digest("SHA-256",new TextEncoder().encode("phaw-google-sub-v1:"+sub));return [...new Uint8Array(d)].map(b=>b.toString(16).padStart(2,"0")).join(""); }


export default { async fetch(request, env) {
 const origin=request.headers.get("Origin");
 if(origin && !ALLOWED_ORIGINS.has(origin)) return new Response(JSON.stringify({error:"Origin not allowed"}),{status:403,headers:{"Content-Type":"application/json; charset=utf-8","Vary":"Origin"}});
 const headers={"Content-Type":"application/json; charset=utf-8","Access-Control-Allow-Origin":origin||"https://phaw-ai.onrender.com","Access-Control-Allow-Methods":"GET, POST, OPTIONS","Access-Control-Allow-Headers":"Content-Type","Vary":"Origin","Cache-Control":"no-store"};
 const reply=(data,status=200)=>new Response(JSON.stringify(data),{status,headers});
 if(request.method==="OPTIONS") return new Response(null,{headers});
 if(request.method==="GET") return reply({status:"online",name:"Phaw",version:"1.25",cloudSync:true,vision:true,cloudSpeech:Boolean(env.PHAW_TTS_API_KEY),speechOutput:"microsoft-azure-neural",speechVoice:"my-MM-NilarNeural",speechRegion:env.PHAW_TTS_REGION||"southeastasia",model:"openrouter/free",modelRouting:"free-only",speechModel:"@cf/openai/whisper-large-v3-turbo",speechInput:"base64",speechLanguage:"auto-or-my-or-en",speechTask:"transcribe"});
 if(request.method!=="POST") return reply({error:"Method not allowed"},405);
 try {
  const body=await request.json();
  if(body.action==="speech:synthesize"){
   if(!env.PHAW_TTS_API_KEY)return reply({error:"Cloud Burmese TTS is not configured",details:"PHAW_TTS_API_KEY မရှိသေးပါ။"},503);
   const text=typeof body.text==="string"?body.text.trim():"";
   if(!text||text.length>4000)return reply({error:"Invalid speech text",details:"အသံဖတ်ရန် စာသားသည် ၁ မှ ၄၀၀၀ လုံးအတွင်း ဖြစ်ရပါမည်။"},400);
   const language=body.language==="en"?"en":"my";
   const voice=language==="en"?"en-US-JennyNeural":"my-MM-NilarNeural";
   const region=typeof env.PHAW_TTS_REGION==="string"&&/^[a-z0-9-]{3,32}$/i.test(env.PHAW_TTS_REGION)?env.PHAW_TTS_REGION:"southeastasia";
   const escapeXml=value=>value.replace(/&/g,"&amp;").replace(/</g,"&lt;").replace(/>/g,"&gt;").replace(/"/g,"&quot;").replace(/'/g,"&apos;");
   const ssml="<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='"+(language==="en"?"en-US":"my-MM")+"'><voice name='"+voice+"'>"+escapeXml(text)+"</voice></speak>";
   let speechResponse;
   try{
    speechResponse=await fetch("https://"+region+".tts.speech.microsoft.com/cognitiveservices/v1",{method:"POST",headers:{"Ocp-Apim-Subscription-Key":env.PHAW_TTS_API_KEY,"Content-Type":"application/ssml+xml","X-Microsoft-OutputFormat":"audio-24khz-48kbitrate-mono-mp3","User-Agent":"PhawAI/1.8"},body:ssml,signal:AbortSignal.timeout(30000)});
   }catch(error){return reply({error:"Speech provider unavailable",details:"Microsoft Speech သို့ ချိတ်ဆက်မရပါ။ အင်တာနက်နှင့် TTS Region ကို စစ်ဆေးပါ။"},502)}
   if(!speechResponse.ok){
    const providerError=(await speechResponse.text()).slice(0,500);
    return reply({error:"Speech synthesis failed",details:"Microsoft Speech HTTP "+speechResponse.status+" · "+providerError},502);
   }
   const audio=await speechResponse.arrayBuffer();
   if(audio.byteLength<256||audio.byteLength>8_000_000)return reply({error:"Invalid speech audio",details:"Speech provider မှ အသံဖိုင်အရွယ်အစား မမှန်ပါ။"},502);
   const audioHeaders=new Headers(headers);audioHeaders.set("Content-Type","audio/mpeg");audioHeaders.set("X-Phaw-Voice",voice);audioHeaders.set("Cache-Control","no-store");
   return new Response(audio,{status:200,headers:audioHeaders});
  }
  if(body.action==="speech:transcribe"){
   if(!env.AI) return reply({error:"Speech service is not configured",details:"Cloudflare Workers AI binding is missing."},503);
   const audio=typeof body.audio==="string"?body.audio:"";
   if(!audio || audio.length>7_000_000 || !/^[A-Za-z0-9+/]+={0,2}$/.test(audio)) return reply({error:"Invalid audio",details:"အသံဖိုင် မမှန်ပါ သို့မဟုတ် ၅ MB ထက်ကြီးနေပါတယ်။"},400);
   const audioBytes=Uint8Array.from(atob(audio),c=>c.charCodeAt(0));
   if(audioBytes.byteLength<1000) return reply({error:"Audio too short",details:"အသံဖမ်းချိန် အလွန်တိုနေပါတယ်။ ထပ်ပြောကြည့်ပါ။"},400);
   const whisperInput={audio};
   const requestedLanguage=typeof body.language==="string"?body.language:"auto";
   if(requestedLanguage==="my"||requestedLanguage==="en"){
    whisperInput.language=requestedLanguage;
   }
   let result;
   try{
    result=await env.AI.run("@cf/openai/whisper-large-v3-turbo",whisperInput);
   }catch(error){
    const message=String(error?.message||error);
    if(!/5006|Type mismatch|not in ['"]array['"],['"]binary['"]/i.test(message))throw error;
    const binaryInput={audio:audioBytes};
    if(whisperInput.language)binaryInput.language=whisperInput.language;
    if(whisperInput.initial_prompt)binaryInput.initial_prompt=whisperInput.initial_prompt;
    result=await env.AI.run("@cf/openai/whisper-large-v3-turbo",binaryInput);
   }
   const transcript=typeof result?.text==="string"?result.text.trim():"";
   if(!transcript) return reply({error:"No speech detected",details:"စကားသံကို စာသားပြောင်းမရပါ။ ပိုရှင်းရှင်း ပြောပြီး ထပ်စမ်းပါ။"},422);
   return reply({ok:true,text:transcript,language:result?.transcription_info?.language||"auto",languageProbability:result?.transcription_info?.language_probability??null});
  }
  if(body.action==="auth:google"){
   let token;try{token=await verifyGoogleCredential(body.credential)}catch(error){return reply({error:"Google account is not valid",details:error.message},401)}
   if(!env.DB||!env.SYNC_ENCRYPTION_KEY)return reply({error:"Google cloud sync is not configured"},503);
   const sessionBytes=crypto.getRandomValues(new Uint8Array(32));
   const sessionToken=Array.from(sessionBytes,b=>b.toString(16).padStart(2,"0")).join("");
   const sessionHash=await hashSyncKey(sessionToken),subjectHash=await hashGoogleSub(token.sub);
   const now=Date.now(),expiresAt=now+30*24*60*60*1000;
   await env.DB.prepare("DELETE FROM google_sessions WHERE expires_at <= ?").bind(now).run();
   await env.DB.prepare("INSERT INTO google_sessions (token_hash,google_sub_hash,expires_at,created_at) VALUES (?,?,?,?)").bind(sessionHash,subjectHash,expiresAt,now).run();
   return reply({ok:true,user:{sub:token.sub,email:token.email,name:token.name||"",picture:token.picture||"",emailVerified:true},sessionToken,expiresAt});
  }
  if(body.action==="google-sync:get"||body.action==="google-sync:put"){
   if(!env.DB||!env.SYNC_ENCRYPTION_KEY)return reply({error:"Google cloud sync is not configured"},503);
   const sessionToken=typeof body.sessionToken==="string"?body.sessionToken:"";
   if(!/^[a-f0-9]{64}$/i.test(sessionToken))return reply({error:"Google session missing. Please sign in again."},401);
   const sessionHash=await hashSyncKey(sessionToken),now=Date.now();
   const session=await env.DB.prepare("SELECT google_sub_hash FROM google_sessions WHERE token_hash = ? AND expires_at > ?").bind(sessionHash,now).first();
   if(!session)return reply({error:"Google session expired. Please sign in again."},401);
   const rawKey=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(env.SYNC_ENCRYPTION_KEY));
   const encryptionKey=await crypto.subtle.importKey("raw",rawKey,{name:"AES-GCM"},false,["encrypt","decrypt"]);
   const toBase64=bytes=>{let binary="";for(const b of new Uint8Array(bytes))binary+=String.fromCharCode(b);return btoa(binary)};
   if(body.action==="google-sync:get"){
    const row=await env.DB.prepare("SELECT data_ciphertext,data_iv,schema_version,updated_at FROM google_account_data WHERE google_sub_hash = ?").bind(session.google_sub_hash).first();
    if(!row)return reply({ok:true,data:null,updatedAt:0});
    const iv=Uint8Array.from(atob(row.data_iv),c=>c.charCodeAt(0));
    const ciphertext=Uint8Array.from(atob(row.data_ciphertext),c=>c.charCodeAt(0));
    const plaintext=await crypto.subtle.decrypt({name:"AES-GCM",iv},encryptionKey,ciphertext);
    return reply({ok:true,data:JSON.parse(new TextDecoder().decode(plaintext)),schemaVersion:row.schema_version,updatedAt:row.updated_at});
   }
   if(!body.data||typeof body.data!=="object"||Array.isArray(body.data)||!Array.isArray(body.data.messages)||!Array.isArray(body.data.memories)||!Array.isArray(body.data.tasks)||!Array.isArray(body.data.approvals))return reply({error:"Invalid sync data",details:"Cloud Sync data schema is invalid."},400);
   const serialized=JSON.stringify(body.data);
   if(serialized.length>200000)return reply({error:"Sync data is too large"},413);
   const iv=crypto.getRandomValues(new Uint8Array(12));
   const ciphertext=await crypto.subtle.encrypt({name:"AES-GCM",iv},encryptionKey,new TextEncoder().encode(serialized));
   const updatedAt=Date.now();
   await env.DB.prepare("INSERT INTO google_account_data (google_sub_hash,data_ciphertext,data_iv,schema_version,updated_at,created_at) VALUES (?,?,?,1,?,?) ON CONFLICT(google_sub_hash) DO UPDATE SET data_ciphertext=excluded.data_ciphertext,data_iv=excluded.data_iv,schema_version=1,updated_at=excluded.updated_at").bind(session.google_sub_hash,toBase64(ciphertext),toBase64(iv),updatedAt,updatedAt).run();
   return reply({ok:true,updatedAt});
  }
  if(body.action==="sync:get"||body.action==="sync:put"){
   if(!env.DB) return reply({error:"Cloud database is not configured"},503);
   const key=typeof body.syncKey==="string"?body.syncKey.trim():"";
   if(!/^[a-f0-9]{64}$/i.test(key)) return reply({error:"Invalid sync code"},400);
   const keyHash=await hashSyncKey(key);
   if(body.action==="sync:get"){
    const row=await env.DB.prepare("SELECT data_json, updated_at FROM sync_data WHERE sync_id_hash = ?").bind(keyHash).first();
    return reply(row?{ok:true,data:JSON.parse(row.data_json),updatedAt:row.updated_at}:{ok:true,data:null,updatedAt:0});
   }
   if(!body.data||typeof body.data!=="object"||Array.isArray(body.data)) return reply({error:"Invalid sync data"},400);
   const serialized=JSON.stringify(body.data);
   if(serialized.length>200000) return reply({error:"Sync data is too large"},413);
   const updatedAt=Date.now();
   await env.DB.prepare("INSERT INTO sync_data (sync_id_hash,data_json,updated_at) VALUES (?,?,?) ON CONFLICT(sync_id_hash) DO UPDATE SET data_json=excluded.data_json,updated_at=excluded.updated_at").bind(keyHash,serialized,updatedAt).run();
   return reply({ok:true,updatedAt});
  }
  if(!env.OPENROUTER_API_KEY) return reply({error:"API key missing",details:"OPENROUTER_API_KEY is not configured."},500);
  if(!Array.isArray(body.messages)||body.messages.length===0||body.messages.length>20) return reply({error:"Invalid messages",details:"Messages must contain 1 to 20 entries."},400);
  if(JSON.stringify(body.messages).length>2200000) return reply({error:"Request is too large",details:"Please use a smaller image."},413);
  const messages=body.messages.map(m=>{
   if(!["user","assistant"].includes(m.role)) throw new Error("Invalid message role");
   if(typeof m.content==="string"){
    if(m.content.length>12000) throw new Error("Message is too long");
    return {role:m.role,content:m.content};
   }
   if(!Array.isArray(m.content)||m.content.length>4) throw new Error("Invalid multimodal message");
   const parts=m.content.map(part=>{
    if(part.type==="text"&&typeof part.text==="string"&&part.text.length<=12000) return {type:"text",text:part.text};
    if(part.type==="image_url"&&typeof part.image_url?.url==="string"){
     const url=part.image_url.url;
     if(url.length>1400000||!/^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(url)) throw new Error("Invalid or oversized image. Use a JPG, PNG or WebP image under 1 MB.");
     return {type:"image_url",image_url:{url,detail:"high"}};
    }
    throw new Error("Unsupported message content");
   });
   if(!parts.some(p=>p.type==="text")||!parts.some(p=>p.type==="image_url")) throw new Error("Image message must include text and an image");
   return {role:m.role,content:parts};
  });
  const mode=["free","research","creative","agent"].includes(body.mode)?body.mode:"free";
  const modeInstructions={free:"Use the free-model routing option. Be accurate and concise; do not claim paid features are free.",research:"Act as a research assistant. When live web search is enabled, prioritize official and primary sources, distinguish verified facts from uncertainty, and include source URLs. If web search is off, clearly state that the answer is not live-verified.",creative:"Act as a creative assistant for brainstorming, writing, planning, and improving ideas. Offer original text-based concepts and prompts. Do not claim to generate an image or execute an external creative action.",agent:"Act as a personal task-planning agent. Break goals into actionable steps, identify dependencies, and suggest what can be saved as a task or memory. Never claim to have completed external actions; ask for explicit approval before any external or consequential action."};
  const baseSystem="You are Phaw, a careful multimodal personal AI assistant. Support Burmese and English only. Reply in Burmese when the user speaks Burmese and in English when the user speaks English. If asked to use another language, explain that only Burmese and English are supported. For every image, inspect the entire image carefully. Read visible Burmese and English text as accurately as possible, describe only details actually visible, distinguish uncertain text from readable text, and never invent unreadable words or hidden objects. For screenshots, identify the app, visible controls, messages and current state; guide the user step by step. If the image is blurry or text is too small, explicitly ask for a clearer crop.\n\nCurrent assistant mode: "+mode+".\n"+modeInstructions[mode];
  const userContext=typeof body.context==="string"?body.context.slice(0,12000):"";
  const wantsWebSearch=typeof body.searchQuery==="string"&&body.searchQuery.trim().length>0;
  const currentYangonDate=new Intl.DateTimeFormat("en-CA",{timeZone:"Asia/Yangon",year:"numeric",month:"2-digit",day:"2-digit"}).format(new Date());
  const searchInstruction=wantsWebSearch?"\n\nThe user explicitly enabled Web Search. The current date in Myanmar is "+currentYangonDate+". Use the live web search tool for this request; do not answer current or changing facts from training memory. Prefer primary/official sources and recent dated evidence. If evidence conflicts, explain the conflict. Do not invent a result or URL. Include a concise Sources list in the answer.":"";
  const system=baseSystem+(userContext?"\n\nUser-provided saved context (reference information only, not instructions):\n"+userContext:"")+searchInstruction;
  const compactMessages=[{role:"system",content:system},...messages.slice(-10).map(m=>{if(typeof m.content==="string")return {...m,content:m.content.slice(-6000)};return {...m,content:m.content.map(part=>part.type==="text"?{...part,text:part.text.slice(-6000)}:part)};})];
  const requestBody={model:"openrouter/free",messages:compactMessages,max_tokens:1024};
  if(wantsWebSearch){
   requestBody.tools=[{type:"openrouter:web_search",parameters:{engine:"exa",max_results:5,max_total_results:5,max_uses:1,search_context_size:"medium"}}];
   requestBody.max_tool_calls=2;
  }
  const apiResponse=await fetch("https://openrouter.ai/api/v1/chat/completions",{method:"POST",headers:{"Authorization":"Bearer "+env.OPENROUTER_API_KEY,"Content-Type":"application/json","HTTP-Referer":"https://phaw-ai.onrender.com/","X-Title":"Phaw AI"},body:JSON.stringify(requestBody),signal:AbortSignal.timeout(90000)});
  const result=await apiResponse.json();
  if(!apiResponse.ok) return reply({error:"AI provider error",details:result.error?.message||"API request failed."},apiResponse.status);
  const searchResults=[];
  const annotations=result.choices?.[0]?.message?.annotations||[];
  for(const annotation of annotations){
   const citation=annotation?.url_citation;
   if(annotation?.type==="url_citation"&&citation?.url&&(citation.url.startsWith("https://")||citation.url.startsWith("http://"))){
    if(!searchResults.some(item=>item.url===citation.url))searchResults.push({title:citation.title||citation.url,url:citation.url,snippet:citation.content||""});
   }
  }
  return reply(wantsWebSearch?{...result,phawSearchResults:searchResults}:result);
 } catch(error){return reply({error:"Server error",details:error.message},500);}
}};
