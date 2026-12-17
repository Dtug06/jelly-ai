import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {createHash} from 'node:crypto';
import {execFileSync} from 'node:child_process';
const resource='backend/src/main/resources/identity/jelly-canon-v1.txt';
test('approved canon resource preserves its exact UTF8 LF fingerprint',()=>{
 const bytes=fs.readFileSync(resource);
 assert.equal(createHash('sha256').update(bytes).digest('hex'),'a1cbcbfe9d321bf892925e34d0b6d4c86c209b415315fcde3772eca4cd80f5f7');
});
test('canon checkout line endings stay LF with core.autocrlf enabled',()=>{
 const attributes=execFileSync('git',['check-attr','eol','--',resource],{encoding:'utf8'}).trim();
 assert.equal(attributes,resource+': eol: lf');
});
