import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { checkLinks } from './doc-rules.mjs';
function fixture(run) {
    const root = fs.mkdtempSync(path.join(os.tmpdir(), 'jelly-doc-test-'));
    try {
        fs.writeFileSync(path.join(root, 'target.md'), '# Hello World\n# Hello World\n# Tiếng Việt\n<a id="custom"></a>\n');
        run(root);
    }
    finally {
        fs.rmSync(root, { recursive: true, force: true });
    }
}
test('links: missing local target is rejected', () => fixture(root => { assert.equal(checkLinks(root, 'a.md', '[bad](missing.md)').length, 1); }));
test('links: missing anchor is rejected', () => fixture(root => { assert.equal(checkLinks(root, 'a.md', '[bad](target.md#absent)').length, 1); }));
test('links: inline/reference/shortcut/duplicate/unicode/explicit anchors accepted', () => fixture(root => { assert.deepEqual(checkLinks(root, 'a.md', '[a](target.md#hello-world-1) [b][dest] [shortcut]\n[dest]: target.md#tiếng-việt\n[shortcut]: target.md#custom'), []); }));
test('links: unresolved explicit reference rejected', () => fixture(root => { assert.equal(checkLinks(root, 'a.md', '[label][undefined]').length, 1); }));
test('links: fenced and inline code examples are not requirements', () => fixture(root => { assert.deepEqual(checkLinks(root, 'a.md', '```md\n[x](missing.md)\n```\n`[x](missing.md)`'), []); }));
test('links: external protocols are not local paths', () => fixture(root => { assert.deepEqual(checkLinks(root, 'a.md', '[x](https://example.com/a) [e](mailto:owner@example.com)'), []); }));
import { checkDecisions, checkTaskStates } from './doc-rules.mjs';
test('relations: contradictory decision status rejected', () => assert.equal(checkDecisions([{ id: 'D08', status: 'P' }], [{ id: 'D08', status: 'Approved' }]).length, 1));
test('relations: future matching approval and scope accepted', () => assert.deepEqual(checkDecisions([{ id: 'D08', status: 'Approved', scope: 'synthetic pilot' }], [{ id: 'D08', status: 'Approved', scope: 'synthetic pilot' }]), []));
test('relations: explicit scope mismatch and unknown decision rejected', () => assert.equal(checkDecisions([{ id: 'D08', status: 'Approved', scope: 'pilot' }], [{ id: 'D08', status: 'Approved', scope: 'production' }, { id: 'D99', status: 'P' }]).length, 2));
test('relations: legitimate task transition accepted when current records agree', () => assert.deepEqual(checkTaskStates([{ id: 'S1-02', status: 'READY' }], [{ id: 'S1-02', status: 'READY' }]), []));
test('relations: conflicting task status rejected', () => assert.equal(checkTaskStates([{ id: 'S1-02', status: 'DRAFT' }], [{ id: 'S1-02', status: 'READY' }]).length, 1));
import { checkManifest, checkIds } from './doc-rules.mjs';
const fields = ['task', 'repository', 'working_tree', 'specification', 'authoritative_sources', 'approved_decisions', 'references', 'dependencies', 'affected_modules', 'existing_tests', 'security_constraints', 'out_of_scope', 'open_questions', 'freshness'];
test('manifest: missing fields rejected', () => assert.ok(checkManifest('task: value').length > 0));
test('manifest: blank or unjustified N/A rejected', () => assert.equal(checkManifest(fields.map(f => f + ': ' + (f === 'task' ? 'N/A' : f === 'freshness' ? '' : 'value')).join('\n')).length, 2));
test('manifest: complete fields with justified N/A accepted', () => assert.deepEqual(checkManifest(fields.map(f => f + ': ' + (f === 'approved_decisions' ? 'N/A - documentation process only' : 'value')).join('\n')), []));
test('IDs: unknown requirement rejected, code example ignored', () => assert.equal(checkIds('PR-99\n```\nPR-98\n```', new Set(['PR-01'])).length, 1));
test('IDs: archive has no current semantic assertions', () => assert.deepEqual(checkIds('PR-99', new Set(), { archived: true }), []));
test('links: code-formatted heading text contributes to anchor', () => fixture(root => { fs.writeFileSync(path.join(root, 'target.md'), '# Use `Clock` safely\n'); assert.deepEqual(checkLinks(root, 'a.md', '[x](target.md#use-clock-safely)'), []); }));
test('links: setext headings support anchors', () => fixture(root => { fs.writeFileSync(path.join(root, 'target.md'), 'Setext title\n============\n'); assert.deepEqual(checkLinks(root, 'a.md', '[x](target.md#setext-title)'), []); }));
import { checkLifecycle } from './doc-rules.mjs';
const policy = { defaults: { review: 'NOT_REQUESTED', release: 'NOT_RELEASED' }, implementation: ['DRAFT', 'READY', 'IN_PROGRESS', 'BLOCKED', 'COMPLETE'], review: ['NOT_REQUESTED', 'PENDING', 'CHANGES_REQUESTED', 'ACCEPTED'], release: ['NOT_RELEASED', 'RELEASED'], allowedReview: { DRAFT: ['NOT_REQUESTED'], READY: ['NOT_REQUESTED'], IN_PROGRESS: ['NOT_REQUESTED', 'CHANGES_REQUESTED'], BLOCKED: ['NOT_REQUESTED', 'CHANGES_REQUESTED'], COMPLETE: ['NOT_REQUESTED', 'PENDING', 'CHANGES_REQUESTED', 'ACCEPTED'] }, transitions: { DRAFT: ['READY', 'BLOCKED'], READY: ['IN_PROGRESS', 'BLOCKED', 'DRAFT'], IN_PROGRESS: ['COMPLETE', 'BLOCKED'], BLOCKED: ['DRAFT', 'READY', 'IN_PROGRESS'], COMPLETE: ['IN_PROGRESS'] }, releaseRequires: { implementation: 'COMPLETE', review: 'ACCEPTED' } };
const state = (implementation, review = 'NOT_REQUESTED', release = 'NOT_RELEASED', extra = {}) => ({ implementation, review, release, ...extra });
test('lifecycle: complete/pending/unreleased is valid and not DONE', () => assert.deepEqual(checkLifecycle(state('COMPLETE', 'PENDING'), policy), []));
test('lifecycle: invalid review/implementation combination rejected', () => assert.ok(checkLifecycle(state('DRAFT', 'PENDING'), policy).length));
test('lifecycle: release without acceptance rejected', () => assert.ok(checkLifecycle(state('COMPLETE', 'PENDING', 'RELEASED'), policy).length));
test('lifecycle: accepted requires approval evidence', () => assert.ok(checkLifecycle(state('COMPLETE', 'ACCEPTED'), policy).length));
test('lifecycle: accepted unreleased and separately evidenced release valid', () => { assert.deepEqual(checkLifecycle(state('COMPLETE', 'ACCEPTED', 'NOT_RELEASED', { approvalEvidence: 'owner review ref' }), policy), []); assert.deepEqual(checkLifecycle(state('COMPLETE', 'ACCEPTED', 'RELEASED', { approvalEvidence: 'owner review ref', releaseEvidence: 'release ref' }), policy), []); });
test('lifecycle: valid READY to IN_PROGRESS and invalid DRAFT to COMPLETE', () => { assert.deepEqual(checkLifecycle(state('IN_PROGRESS'), policy, state('READY')), []); assert.ok(checkLifecycle(state('COMPLETE'), policy, state('DRAFT')).length); });
test('lifecycle: unknown implementation rejected', () => assert.ok(checkLifecycle(state('DONE'), policy).length));
import { readLifecyclePolicy, readLifecycleRecord } from './doc-rules.mjs';
test('navigation: workflow policy is consumed from its marked block', () => assert.deepEqual(readLifecyclePolicy('<!-- lifecycle-policy -->\n```json\n{"implementation":["DRAFT"]}\n```'), { implementation: ['DRAFT'] }));
test('navigation: missing policy fails closed', () => assert.throws(() => readLifecyclePolicy('# missing')));
test('metadata: implementation, owner review, release read independently', () => assert.deepEqual(readLifecycleRecord('Implementation: COMPLETE\nOwner review: PENDING\nRelease: NOT_RELEASED', policy), state('COMPLETE', 'PENDING')));
test('metadata: legacy DRAFT record uses documented defaults', () => assert.deepEqual(readLifecycleRecord('Status: DRAFT — NOT READY.', policy), state('DRAFT')));
test('navigation: actual record-storage anchors and template links resolve', () => { const root = path.resolve(import.meta.dirname, '../..'); for (const file of ['docs/engineering/CONTEXT_GUIDE.md', 'docs/tasks/TASK_TEMPLATE.md', 'docs/engineering/templates/CHANGE_IMPACT.md', 'docs/engineering/templates/TDD_INCREMENT.md', 'docs/engineering/templates/HANDOFF.md'])
    assert.deepEqual(checkLinks(root, file, fs.readFileSync(path.join(root, file), 'utf8')), []); });
test('navigation: README is branch-neutral and report has no machine path', () => { const root = path.resolve(import.meta.dirname, '../..'); assert.doesNotMatch(fs.readFileSync(path.join(root, 'README.md'), 'utf8'), /feat\/|\b[a-f0-9]{40}\b|pending feature branch/i); assert.doesNotMatch(fs.readFileSync(path.join(root, 'docs/verification/ENGINEERING_REFACTOR_REPORT.md'), 'utf8'), /[A-Za-z]:[\\/]/); });

import {readTaskTable} from './doc-rules.mjs';
test('main legacy readiness table is DRAFT without interpreting approval conditions as implementation',()=>{const rows=readTaskTable('All four tasks are DRAFT.\n| S1-01 | D12/D13 approved when ready | planned |',policy);assert.deepEqual(rows,[{id:'S1-01',...state('DRAFT')}])});
test('legacy table without explicit status fails closed',()=>assert.throws(()=>readTaskTable('| S1-01 | readiness unknown |',policy)));
test('structured table permits future explicit lifecycle status',()=>assert.deepEqual(readTaskTable('| Task | Implementation | Owner review | Release |\n| S1-02 | READY | NOT_REQUESTED | NOT_RELEASED |',policy),[{id:'S1-02',...state('READY')}]));
