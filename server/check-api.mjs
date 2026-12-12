import {readFileSync} from 'node:fs';
import {randomUUID} from 'node:crypto';
import {loadAiConfig} from './ai-config.mjs';
import {createAiProvider} from './ai-provider.mjs';
import {safeError} from './chat-core.mjs';

const config=loadAiConfig();
const imageIndex=process.argv.indexOf('--image');
const message={role:'user',text:imageIndex<0?'Tính 2 + 2. Chỉ trả lời kết quả.':'Đọc đề toán trong ảnh và giải ngắn gọn bằng tiếng Việt.'};
if(imageIndex>=0){const file=process.argv[imageIndex+1];if(!file)throw new Error('Thiếu đường dẫn ảnh kiểm tra.');message.image={mime:/\.jpe?g$/i.test(file)?'image/jpeg':/\.webp$/i.test(file)?'image/webp':'image/png',base64:readFileSync(file).toString('base64')};}
try{
 const result=await createAiProvider(config,{timeoutMs:60000})({requestId:randomUUID(),messages:[message]},{educationLevel:'HIGH_SCHOOL',explanationStyle:'STEP_BY_STEP'});
 console.log(JSON.stringify({available:true,provider:config.provider,model:config.model,mode:imageIndex<0?'text':'image',text:result.text,usage:result.usage}));
}catch(e){const error=safeError(e);console.log(JSON.stringify({available:false,provider:config.provider,model:config.model,status:error.status,code:error.code}));process.exitCode=1;}
