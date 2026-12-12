import {createServer} from 'node:http';
import {randomBytes} from 'node:crypto';
import {fileURLToPath} from 'node:url';
import {createGeminiSetupHandler} from './gemini-setup-core.mjs';

const origin='http://127.0.0.1:8790';
const token=randomBytes(24).toString('hex');
const file=fileURLToPath(new URL('../.env.local',import.meta.url));
const server=createServer(createGeminiSetupHandler({file,token,origin}));
server.requestTimeout=15000;server.headersTimeout=10000;
server.listen(8790,'127.0.0.1',()=>console.log(JSON.stringify({setupUrl:`${origin}/setup/${token}`,envName:'GEMINI_API_KEY',target:file})));
server.on('error',()=>{console.error('Không mở được trang cấu hình Gemini. Kiểm tra cổng 8790.');process.exitCode=1;});
