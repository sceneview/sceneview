// Preserve URL-viewer formats while consolidating the old /view implementation.
const {test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const {runInNewContext} = require('node:vm');
function fixture(resources) {
  const blobs = new Map(), requests = [];
  class LocalURL extends URL { static createObjectURL(blob) { const key='blob:'+blobs.size; blobs.set(key,blob); return key; } }
  const context = {window:{},location:{origin:'https://sceneview.dev'},URL:LocalURL,Blob,TextEncoder,TextDecoder,Uint8Array,DataView,atob,
    fetch:async(url,options)=>{ requests.push([url,options]); const value=resources[url]; return {ok:!!value,status:value?200:404,arrayBuffer:async()=>value}; },
    document:{createElement:()=>({}),head:{append(){throw new Error('Unexpected converter load');}}}
  };
  runInNewContext(readFileSync('website-static/assets/model-input.js','utf8'),context);
  return {input:context.window.SVModelInput,blobs,requests};
}
test('glTF resources resolve relative to the model and are packed with correct offsets',async()=>{
  const json={asset:{version:'2.0'},buffers:[{uri:'mesh.bin',byteLength:3},{uri:'data:application/octet-stream;base64,AQIDBA==',byteLength:4}],bufferViews:[{buffer:0,byteLength:3},{buffer:1,byteLength:4}],images:[{uri:'image.png'}]};
  const model='https://example.com/models/scene.gltf';
  const f=fixture({[model]:new TextEncoder().encode(JSON.stringify(json)).buffer,'https://example.com/models/mesh.bin':new Uint8Array([7,8,9]).buffer,'https://example.com/models/image.png':new Uint8Array([0x89,0x50,0x4e,0x47]).buffer});
  const out=await f.input.prepare(model),bytes=await f.blobs.get(out).arrayBuffer(),dv=new DataView(bytes);
  assert.equal(dv.getUint32(0,true),0x46546c67);
  const packed=JSON.parse(new TextDecoder().decode(new Uint8Array(bytes,20,dv.getUint32(12,true))));
  assert.deepEqual(packed.buffers,[{byteLength:12}]);
  assert.equal(packed.bufferViews[1].byteOffset,4);
  assert.equal(packed.images[0].mimeType,'image/png');
  assert.equal(packed.images[0].bufferView,2);
  assert.ok(!('uri' in packed.images[0]));
  assert.equal(f.requests.length,3);
  assert.ok(f.requests.every(([,options])=>options.credentials==='omit'));
});
test('download failures are surfaced instead of opening an empty viewer',async()=>{
  await assert.rejects(fixture({}).input.prepare('https://example.com/missing.glb'),/HTTP 404/);
});
test('the existing 3MF converter accepts the local sample without a browser renderer',()=>{
  const siteRoot = process.env.SITE_ROOT || 'website-static';
  const context={Filament:{},TextEncoder,TextDecoder,Uint8Array,ArrayBuffer,console};
  context.window=context;
  runInNewContext(readFileSync(join(siteRoot,'js/sceneview-web.js'),'utf8'),context);
  assert.equal(typeof context.window.sceneview?.version,'string');
  assert.ok(context.window.sceneview.version.length>0);
  const bytes=readFileSync(join(siteRoot,'models/printed-icosahedron.3mf'));
  const buffer=bytes.buffer.slice(bytes.byteOffset,bytes.byteOffset+bytes.byteLength);
  assert.equal(context.window.sceneview.isThreeMf(buffer),true);
  const glb=context.window.sceneview.threeMfToGlb(buffer);
  const view=new DataView(glb instanceof ArrayBuffer ? glb : glb.buffer, glb.byteOffset || 0);
  assert.equal(view.getUint32(0,true),0x46546c67);
});
