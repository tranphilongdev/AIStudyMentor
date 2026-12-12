import test from 'node:test';import assert from 'node:assert/strict';import {createServer} from 'node:http';
import {createChatHandler} from '../http-handler.mjs';
test('HTTP transport rejects missing auth, wrong MIME and bad JSON; does not expose server errors',async()=>{
 let calls=0;const server=createServer(createChatHandler(async(token,data)=>{calls++;assert.equal(token,'valid');if(data.fail)throw new Error('secret internal detail');return {text:'EXPLICIT TEST FIXTURE'}},{ok:true}));await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const url=`http://127.0.0.1:${server.address().port}`;
 try{
  assert.equal((await fetch(`${url}/health`)).status,200);assert.equal((await fetch(`${url}/unknown`)).status,404);
  assert.equal((await fetch(`${url}/v1/chat`,{method:'POST',headers:{'content-type':'application/json'},body:'{}'})).status,401);
  assert.equal((await fetch(`${url}/v1/chat`,{method:'POST',headers:{authorization:'Bearer valid','content-type':'text/plain'},body:'{}'})).status,415);
  assert.equal((await fetch(`${url}/v1/chat`,{method:'POST',headers:{authorization:'Bearer valid','content-type':'application/json'},body:'{'})).status,400);
  const send=body=>fetch(`${url}/v1/chat`,{method:'POST',headers:{authorization:'Bearer valid','content-type':'application/json'},body:JSON.stringify(body)});
  assert.equal((await (await send({})).json()).text,'EXPLICIT TEST FIXTURE');const failed=await send({fail:true});assert.equal(failed.status,502);assert.equal((await failed.text()).includes('secret'),false);assert.equal(calls,2);
 }finally{server.closeAllConnections();await new Promise(r=>server.close(r));}
});
