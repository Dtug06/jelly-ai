import fs from 'node:fs';
import path from 'node:path';
export function prose(text) {
    let fence = null;
    return text.split(/\r?\n/).map(line => {
        const m = line.match(/^\s{0,3}(`{3,}|~{3,})/);
        if (m) {
            if (!fence)
                fence = m[1];
            else if (m[1][0] === fence[0] && m[1].length >= fence.length)
                fence = null;
            return '';
        }
        return fence ? '' : line.replace(/(`+).*?\1/g, '');
    }).join('\n');
}
export function anchors(text) {
    const found = new Set(), counts = new Map();
    for (const line of prose(text.replace(/^(#{1,6}\s+.*)$/gm, line => line.replace(/`+/g, '')).replace(/^([^\n]+)\n(?:=+|-+)\s*$/gm, '# $1')).split('\n')) {
        const m = line.match(/^\s{0,3}#{1,6}\s+(.+?)(?:\s+#+)?\s*$/);
        if (m) {
            const base = m[1].replace(/<[^>]*>/g, '').replace(/[\[\]*`]/g, '').toLowerCase().replace(/[^\p{L}\p{N}_\-\s]/gu, '').replace(/\s/g, '-');
            let n = counts.get(base) ?? 0;
            let slug = n ? base + '-' + n : base;
            while (found.has(slug)) {
                n++;
                slug = base + '-' + n;
            }
            counts.set(base, n + 1);
            found.add(slug);
        }
        for (const a of line.matchAll(/\b(?:id|name)=["']([^"']+)["']/g))
            found.add(a[1]);
    }
    return found;
}
export function checkLinks(root, file, text) {
    const content = prose(text), refs = new Map(), targets = [], errors = [];
    const normalize = s => s.trim().replace(/\s+/g, ' ').toLowerCase();
    for (const m of content.matchAll(/^\s{0,3}\[([^\]]+)\]:\s*(<[^>]+>|\S+)/gm))
        refs.set(normalize(m[1]), m[2]);
    const body = content.replace(/^\s{0,3}\[[^\]]+\]:.*$/gm, '');
    for (const m of body.matchAll(/!?\[[^\]]*\]\((<[^>]+>|[^\s)]+)(?:\s+["'][^\n]*?["'])?\)/g))
        targets.push(m[1]);
    for (const m of body.matchAll(/!?\[([^\]]+)\]\[([^\]]*)\]/g)) {
        const key = normalize(m[2] || m[1]);
        if (!refs.has(key))
            errors.push(file + ': undefined reference ' + key);
        else
            targets.push(refs.get(key));
    }
    for (const m of body.matchAll(/\[([^\]]+)\](?![\[(])/g)) {
        const target = refs.get(normalize(m[1]));
        if (target)
            targets.push(target);
    }
    for (let target of targets) {
        target = target.replace(/^<|>$/g, '');
        if (/^[a-z][a-z0-9+.-]*:/i.test(target) || target.startsWith('//'))
            continue;
        try {
            const split = target.indexOf('#'), fragment = split >= 0 ? decodeURIComponent(target.slice(split + 1)) : '';
            const relative = decodeURIComponent((split >= 0 ? target.slice(0, split) : target).split('?')[0]);
            const resolved = relative ? (relative.startsWith('/') ? path.resolve(root, '.' + relative) : path.resolve(root, path.dirname(file), relative)) : path.resolve(root, file);
            if (!fs.existsSync(resolved)) {
                errors.push(file + ': missing ' + target);
                continue;
            }
            if (fragment && /\.md$/i.test(resolved) && !anchors(fs.readFileSync(resolved, 'utf8')).has(fragment))
                errors.push(file + ': missing anchor ' + target);
        }
        catch {
            errors.push(file + ': invalid target ' + target);
        }
    }
    return errors;
}
export function decisionStatus(value) { const s = value.trim().toUpperCase(); return /^(APPROVED|ACCEPTED|C)(?:\b|$)/.test(s) ? 'APPROVED' : /^(P|PROPOSED)(?:\b|\/)/.test(s) ? 'PROPOSED' : /^(V|UNVERIFIED)$/.test(s) ? 'UNVERIFIED' : s; }
export function checkDecisions(authority, records) {
    const map = new Map(authority.map(r => [r.id, r])), errors = [];
    for (const r of records) {
        const source = map.get(r.id);
        if (!source)
            errors.push('Unknown decision ' + r.id);
        else if (decisionStatus(source.status) !== decisionStatus(r.status))
            errors.push('Decision status conflict ' + r.id);
        else if (source.scope && r.scope && source.scope.trim().toLowerCase() !== r.scope.trim().toLowerCase())
            errors.push('Decision scope conflict ' + r.id);
    }
    return errors;
}
export function checkTaskStates(authority, records) {
    const map = new Map(authority.map(r => [r.id, r.status.trim().toUpperCase()]));
    return records.flatMap(r => !map.has(r.id) ? ['Unknown task ' + r.id] : map.get(r.id) !== r.status.trim().toUpperCase() ? ['Task status conflict ' + r.id] : []);
}
export const manifestFields = ['task', 'repository', 'working_tree', 'specification', 'authoritative_sources', 'approved_decisions', 'references', 'dependencies', 'affected_modules', 'existing_tests', 'security_constraints', 'out_of_scope', 'open_questions', 'freshness'];
export function checkManifest(text) {
    const values = new Map();
    let key;
    for (const line of text.split(/\r?\n/)) {
        if (line.trim().startsWith('#'))
            continue;
        const m = line.match(/^([a-z_]+):\s*(.*)$/);
        if (m) {
            key = m[1];
            values.set(key, m[2].trim());
        }
        else if (key && line.trim())
            values.set(key, values.get(key) + ' ' + line.trim());
    }
    return manifestFields.flatMap(f => !values.has(f) ? ['Missing manifest field ' + f] : !values.get(f) || /^(?:null|~|N\/A)$/i.test(values.get(f)) ? ['Blank/unjustified manifest field ' + f] : []);
}
export function checkIds(text, known, { archived = false } = {}) {
    if (archived)
        return [];
    return [...new Set(prose(text).replace(/<details>[\s\S]*?<\/details>/gi, '').match(/\b(?:PR|BR|CT|AT)-\d{2}\b|\bD\d{2}\b/g) ?? [])].filter(id => !known.has(id)).map(id => 'Unknown reference ' + id);
}
export function checkLifecycle(record, policy, previous) {
    const errors = [];
    for (const key of ['implementation', 'review', 'release'])
        if (!policy[key].includes(record[key]))
            errors.push('Unknown ' + key + ' status: ' + record[key]);
    if (errors.length)
        return errors;
    if (!policy.allowedReview[record.implementation].includes(record.review))
        errors.push('Invalid review/implementation combination');
    if (record.review === 'ACCEPTED' && !record.approvalEvidence)
        errors.push('Accepted requires owner approval evidence');
    if (record.release === 'RELEASED') {
        if (record.implementation !== policy.releaseRequires.implementation || record.review !== policy.releaseRequires.review)
            errors.push('Release requires completed accepted implementation');
        if (!record.releaseEvidence)
            errors.push('Released requires release evidence');
    }
    if (previous && previous.implementation !== record.implementation && !policy.transitions[previous.implementation]?.includes(record.implementation))
        errors.push('Invalid implementation transition');
    return errors;
}
export function readLifecyclePolicy(text) {
    const block = text.match(/<!-- lifecycle-policy -->\s*```json\s*([\s\S]*?)```/);
    if (!block)
        throw Error('Missing canonical lifecycle policy');
    return JSON.parse(block[1]);
}
export function readLifecycleRecord(text, policy) {
    const value = name => text.match(new RegExp('^' + name + ':\\s*([A-Z_]+)', 'm'))?.[1];
    const implementation = value('Implementation') ?? value('Status');
    if (!implementation)
        return null;
    return { implementation, review: value('Owner review') ?? policy.defaults.review, release: value('Release') ?? policy.defaults.release,
        ...(text.match(/^Owner approval evidence:\s*(.+)$/m) ? { approvalEvidence: text.match(/^Owner approval evidence:\s*(.+)$/m)[1] } : {}),
        ...(text.match(/^Release evidence:\s*(.+)$/m) ? { releaseEvidence: text.match(/^Release evidence:\s*(.+)$/m)[1] } : {}) };
}

export function readTaskTable(skeleton, policy) {
 const structured=/^\| Task \| Implementation \|/m.test(skeleton);
 const rows=[...skeleton.matchAll(/^\|\s*(S1-\d{2})\s*\|([^\n]+)/gm)];
 if(!structured&&!/All four tasks are DRAFT/.test(skeleton))throw Error('Legacy task table lacks explicit collective status; human reconciliation required');
 return rows.map(m=>{const cells=m[2].split('|').map(x=>x.trim());return structured?{id:m[1],implementation:cells[0],review:cells[1],release:cells[2]}:{id:m[1],implementation:'DRAFT',review:policy.defaults.review,release:policy.defaults.release}});
}
