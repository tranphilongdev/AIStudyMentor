import {readFileSync} from 'node:fs';
export const DEFAULT_GEMINI_MODEL='gemini-3.5-flash-lite';

export function parseEnv(text){
 const values={};
 for(const line of text.split(/\r?\n/)){
  const match=/^\s*(?:export\s+)?([A-Z][A-Z0-9_]*)\s*=\s*(.*?)\s*$/.exec(line);
  if(match)values[match[1]]=match[2].replace(/^(['"])(.*)\1$/,'$2');
 }
 return values;
}
export function loadAiConfig({env=process.env,file=new URL('../.env.local',import.meta.url)}={}){
 let local={};try{local=parseEnv(readFileSync(file,'utf8'));}catch(e){if(e.code!=='ENOENT')throw e;}
 const value=name=>env[name]?.trim()||local[name]?.trim();
 const provider=value('MENTOR_AI_PROVIDER')||'gemini';
 if(!['gemini','openai'].includes(provider))throw new Error('MENTOR_AI_PROVIDER chỉ nhận gemini hoặc openai.');
 const model=value(provider==='gemini'?'GEMINI_MODEL':'OPENAI_MODEL')||(provider==='gemini'?DEFAULT_GEMINI_MODEL:'gpt-5.4-mini');
 if(!/^[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}$/.test(model))throw new Error('Tên model AI không hợp lệ.');
 const key=value(provider==='gemini'?'GEMINI_API_KEY':'OPENAI_API_KEY');
 return {provider,model,key};
}
