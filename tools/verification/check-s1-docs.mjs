import fs from 'node:fs';
import path from 'node:path';
import { checkLinks, checkIds, checkDecisions, checkTaskStates, checkManifest, prose, readLifecyclePolicy, readLifecycleRecord, checkLifecycle, readTaskTable } from './doc-rules.mjs';
const root = path.resolve(import.meta.dirname, '../..');
const read = file => fs.readFileSync(path.join(root, file), 'utf8');
function files(dir) { return fs.readdirSync(path.join(root, dir), { withFileTypes: true }).flatMap(e => e.isDirectory() ? files(dir + '/' + e.name) : [dir + '/' + e.name]); }
const current = ['AGENTS.md', 'README.md', ...files('docs').filter(f => f.endsWith('.md') && !f.includes('/history/'))];
const definitionFiles = ['docs/specs/jelly_ai_design_v02/00_README.md', 'docs/specs/jelly_ai_design_v02/01_PRODUCT_FOUNDATION.md', 'docs/specs/jelly_ai_design_v02/03_DOMAIN_MODEL.md', 'docs/specs/jelly_ai_design_v02/08_API_TOOL_CONTRACTS.md', 'docs/specs/jelly_ai_design_v02/10_IMPLEMENTATION_PREPARATION.md'];
const known = new Set();
for (const file of definitionFiles)
    for (const m of read(file).matchAll(/^\|\s*((?:PR|BR|CT|AT)-\d{2}|D\d{2})\s*\|/gm))
        known.add(m[1]);
const errors = [];
for (const file of current) {
    errors.push(...checkLinks(root, file, read(file)));
    const historical = file.startsWith('docs/verification/');
    errors.push(...checkIds(read(file), known, { archived: historical }).map(e => file + ': ' + e));
}
const canonical = [...read(definitionFiles[0]).matchAll(/^\|\s*(D\d{2})\s*\|\s*([^|]+)\|/gm)].map(m => ({ id: m[1], status: m[2] }));
const register = [...read('docs/tasks/S1_DECISION_REGISTER.md').matchAll(/^\|\s*(D\d{2})\s+([^|]+)\|/gm)].map(m => ({ id: m[1], status: m[2] }));
errors.push(...checkDecisions(canonical, register));
const policy = readLifecyclePolicy(read('docs/engineering/DEVELOPMENT_WORKFLOW.md'));
const tasks=readTaskTable(read('docs/tasks/S1_WALKING_SKELETON.md'),policy);
const explicit = [];
for (const file of files('docs/tasks').filter(f => /S1-\d{2}.*\.md$/.test(f))) {
    const record = readLifecycleRecord(read(file), policy);
    if (record)
        explicit.push({ id: path.basename(file).match(/S1-\d{2}/)[0], ...record });
}
for (const record of [...tasks, ...explicit]) {
    const evidence = explicit.find(r => r.id === record.id);
    errors.push(...checkLifecycle({ ...record, approvalEvidence: record.approvalEvidence ?? evidence?.approvalEvidence, releaseEvidence: record.releaseEvidence ?? evidence?.releaseEvidence }, policy).map(e => record.id + ': ' + e));
}
errors.push(...checkTaskStates(tasks.map(r => ({ id: r.id, status: r.implementation })), explicit.map(r => ({ id: r.id, status: r.implementation }))));
for (const record of explicit) {
    const authority = tasks.find(r => r.id === record.id);
    if (authority)
        for (const axis of ['review', 'release'])
            if (authority[axis] !== record[axis])
                errors.push(record.id + ': ' + axis + ' conflict');
}
errors.push(...checkManifest(read('docs/engineering/templates/CONTEXT_MANIFEST.yaml')));
const increment = read('docs/engineering/templates/TDD_INCREMENT.md');
for (const field of ['RED', 'GREEN', 'Refactoring', 'regression', 'selector', 'snapshot'])
    if (!increment.toLowerCase().includes(field.toLowerCase()))
        errors.push('Increment template missing ' + field);
const handoff = read('docs/engineering/templates/HANDOFF.md');
for (const field of ['pending', 'Known failures', 'Next', 'revision'])
    if (!handoff.toLowerCase().includes(field.toLowerCase()))
        errors.push('Handoff missing ' + field);
if (errors.length) {
    console.error(errors.join('\n'));
    process.exitCode = 1;
}
else
    console.log('PASS: ' + current.length + ' Markdown documents; local/reference links/anchors, IDs, decision/task relations and template structure. HUMAN REVIEW REQUIRED: approval provenance/scope in prose, business semantics, duplicate rules, historical interpretation, range references and complex Markdown/YAML constructs.');
