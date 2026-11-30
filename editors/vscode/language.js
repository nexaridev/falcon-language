'use strict';

// Keep offsets intact while removing comments/strings from symbol searches.
function mask(source, strings = true) {
    let result = '', i = 0, depth = 0, quoted = false;
    while (i < source.length) {
        const c = source[i], pair = source.slice(i, i + 2);
        if (depth) {
            if (pair === '/*') { depth++; result += '  '; i += 2; }
            else if (pair === '*/') { depth--; result += '  '; i += 2; }
            else { result += c === '\n' ? '\n' : ' '; i++; }
        } else if (quoted) {
            if (c === '\\' && i + 1 < source.length) {
                result += strings ? '  ' : source.slice(i, i + 2); i += 2;
            } else { result += strings && c !== '\n' ? ' ' : c; i++; if (c === '"' || c === '\n') quoted = false; }
        } else if (pair === '//') {
            while (i < source.length && source[i] !== '\n') { result += ' '; i++; }
        } else if (pair === '/*') { depth = 1; result += '  '; i += 2; }
        else if (c === '"') { quoted = true; result += strings ? ' ' : c; i++; }
        else { result += c; i++; }
    }
    return result;
}

const identifier = '[\\p{L}_][\\p{L}\\p{N}_]*';
function functions(source) {
    const pattern = new RegExp(`\\bfunc\\s+(${identifier})\\s*\\(([^)]*)\\)\\s*(?:->\\s*([^\\s{]+))?`, 'gu');
    return [...mask(source).matchAll(pattern)].map(m => ({
        name: m[1], params: m[2].split(',').map(p => p.trim()).filter(Boolean), result: m[3] || 'void', offset: m.index
    }));
}

function structs(source) {
    const code = mask(source);
    const pattern = new RegExp(`\\bstruct\\s+(${identifier})\\s*\\{([^}]*)\\}`, 'gu');
    return [...code.matchAll(pattern)].map(match => ({
        name: match[1],
        fields: match[2].split(/[,\r\n]+/u).map(field => field.trim()).filter(Boolean)
    }));
}

function imports(source) {
    const pattern = new RegExp(`\\buse\\s+(?:java:(${identifier}(?:\\.${identifier})*)(?:[ \\t]+as[ \\t]+(${identifier}))?|"((?:\\\\.|[^"\\r\\n])*)"\\s+as\\s+(${identifier})|(${identifier})(?:[ \\t]+as[ \\t]+(${identifier}))?)`, 'gu');
    const code = mask(source);
    return [...mask(source, false).matchAll(pattern)].filter(m => code.slice(m.index, m.index + 3) === 'use').map(m => ({
        alias: m[1] ? (m[2] || m[1].split(".").pop()) : (m[4] || m[6] || m[5]),
        path: m[1] ? `java:${m[1]}` : (m[3] === undefined ? `${m[5]}.fc` : m[3].replace(/\\([nrt"\\])/g, (_, c) => ({ n: '\n', r: '\r', t: '\t' }[c] || c))),
        named: m[3] === undefined
    }));
}

function diagnostic(output) {
    const match = /^(.*):(\d+):(\d+): error: (.*)$/m.exec(output.replace(/\r/g, ''));
    return match ? { file: match[1], line: Number(match[2]) - 1, column: Number(match[3]) - 1, message: match[4] } : null;
}

module.exports = { mask, functions, structs, imports, diagnostic, identifier };
