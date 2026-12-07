#!/usr/bin/env node
'use strict';

// Reads installed resources only. Original PNGs and the SQLite catalog are never edited.
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');
const crypto = require('node:crypto');
const { DatabaseSync } = require('node:sqlite');

const PROJECT = path.resolve(__dirname, '..');
const DEFAULT_MODS = 'D:/mc/GT_New_Horizons_2.9.2_Java_17-26/.minecraft/mods';
const DEFAULT_ASSETS = path.join(PROJECT, 'native-android/app/src/main/assets/catalog');
const PNG_SIGNATURE = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const RESOURCE_META = /^assets\/([^/]+)\/textures\/(items|blocks)\/(.+)\.png\.mcmeta$/i;

function hash(bytes) { return crypto.createHash('sha256').update(bytes).digest('hex'); }
function positive(value, label) {
    if (!Number.isInteger(value) || value <= 0 || value > 0x7fffffff) throw Error('Invalid ' + label);
    return value;
}
function pngDimensions(bytes) {
    if (bytes.length < 33 || !bytes.subarray(0, 8).equals(PNG_SIGNATURE) || bytes.toString('ascii', 12, 16) !== 'IHDR') throw Error('Invalid PNG header');
    const width = bytes.readUInt32BE(16), height = bytes.readUInt32BE(20);
    if (!width || !height || width * height > 8 * 1024 * 1024) throw Error('PNG dimensions exceed decoder bounds');
    return { width, height };
}

function readZipDirectory(bytes) {
    const first = Math.max(0, bytes.length - 65557);
    let end = -1;
    for (let i = bytes.length - 22; i >= first; i--) {
        if (bytes.readUInt32LE(i) === 0x06054b50 && i + 22 + bytes.readUInt16LE(i + 20) === bytes.length) { end = i; break; }
    }
    if (end < 0) throw Error('Missing ZIP directory');
    if (bytes.readUInt16LE(end + 4) || bytes.readUInt16LE(end + 6)) throw Error('Split ZIP is unsupported');
    const count = bytes.readUInt16LE(end + 10);
    if (count === 0xffff) throw Error('ZIP64 is unsupported');
    let at = bytes.readUInt32LE(end + 16);
    const entries = new Map();
    for (let i = 0; i < count; i++) {
        if (at + 46 > bytes.length || bytes.readUInt32LE(at) !== 0x02014b50) throw Error('Invalid ZIP directory entry');
        const nameSize = bytes.readUInt16LE(at + 28), extraSize = bytes.readUInt16LE(at + 30), commentSize = bytes.readUInt16LE(at + 32);
        if (at + 46 + nameSize + extraSize + commentSize > bytes.length) throw Error('Truncated ZIP directory');
        const name = bytes.toString('utf8', at + 46, at + 46 + nameSize);
        const entry = { name, method: bytes.readUInt16LE(at + 10), flags: bytes.readUInt16LE(at + 8), crc: bytes.readUInt32LE(at + 16), compressed: bytes.readUInt32LE(at + 20), size: bytes.readUInt32LE(at + 24), offset: bytes.readUInt32LE(at + 42) };
        if (entries.has(name)) throw Error('Duplicate ZIP entry: ' + name);
        entries.set(name, entry);
        at += 46 + nameSize + extraSize + commentSize;
    }
    return entries;
}
function zipRead(bytes, entry, maximum) {
    if (!entry || entry.flags & 1 || entry.size > maximum || entry.compressed > maximum) throw Error('Missing, encrypted or oversized ZIP entry');
    const offset = entry.offset;
    if (offset + 30 > bytes.length || bytes.readUInt32LE(offset) !== 0x04034b50) throw Error('Invalid ZIP local header');
    const start = offset + 30 + bytes.readUInt16LE(offset + 26) + bytes.readUInt16LE(offset + 28);
    if (start + entry.compressed > bytes.length) throw Error('Truncated ZIP payload');
    const packed = bytes.subarray(start, start + entry.compressed);
    const result = entry.method === 0 ? packed : entry.method === 8 ? zlib.inflateRawSync(packed, { maxOutputLength: maximum }) : null;
    if (!result || result.length !== entry.size || zlib.crc32(result) !== entry.crc) throw Error('Invalid ZIP data or CRC');
    return result;
}

function paeth(a, b, c) {
    const prediction = a + b - c, da = Math.abs(prediction - a), db = Math.abs(prediction - b), dc = Math.abs(prediction - c);
    return da <= db && da <= dc ? a : db <= dc ? b : c;
}

// Decode only for equality checks. No transformed image is written or substituted.
// Adam7 images are rejected explicitly rather than guessing frame contents.
function decodePng(bytes) {
    const { width, height } = pngDimensions(bytes);
    const depth = bytes[24], type = bytes[25];
    const channels = ({ 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 })[type];
    const depths = ({ 0: [1, 2, 4, 8, 16], 2: [8, 16], 3: [1, 2, 4, 8], 4: [8, 16], 6: [8, 16] })[type];
    if (!channels || !depths.includes(depth) || bytes[26] || bytes[27]) throw Error('Unsupported PNG color or compression');
    if (bytes[28]) throw Error('Interlaced PNG is unsupported for equality validation');
    const data = []; let palette, transparent, sawEnd = false, headers = 0;
    for (let at = 8; at + 12 <= bytes.length;) {
        const size = bytes.readUInt32BE(at), end = at + 12 + size;
        if (end > bytes.length) throw Error('Truncated PNG chunk');
        const name = bytes.toString('ascii', at + 4, at + 8), payload = bytes.subarray(at + 8, at + 8 + size);
        if (zlib.crc32(bytes.subarray(at + 4, at + 8 + size)) !== bytes.readUInt32BE(at + 8 + size)) throw Error('Invalid PNG chunk CRC');
        if (name === 'IHDR') { if (at !== 8 || size !== 13 || ++headers !== 1) throw Error('Invalid PNG IHDR'); }
        else if (name === 'IDAT') data.push(payload);
        else if (name === 'PLTE') palette = payload;
        else if (name === 'tRNS') transparent = payload;
        else if (name === 'IEND') { if (size) throw Error('Invalid PNG IEND'); sawEnd = true; break; }
        else if (name[0] === name[0].toUpperCase()) throw Error('Unsupported critical PNG chunk: ' + name);
        at = end;
    }
    if (!sawEnd || !data.length) throw Error('Incomplete PNG');
    if (type === 3 && (!palette || palette.length % 3 || palette.length > 768)) throw Error('Invalid PNG palette');
    const stride = Math.ceil(width * channels * depth / 8), bpp = Math.max(1, Math.ceil(channels * depth / 8));
    const expected = (stride + 1) * height;
    const raw = zlib.inflateSync(Buffer.concat(data), { maxOutputLength: expected });
    if (raw.length !== expected) throw Error('Invalid PNG scanline length');
    const unpacked = Buffer.alloc(stride * height);
    for (let y = 0; y < height; y++) {
        const filter = raw[y * (stride + 1)];
        if (filter > 4) throw Error('Invalid PNG filter');
        for (let x = 0; x < stride; x++) {
            const left = x >= bpp ? unpacked[y * stride + x - bpp] : 0;
            const up = y > 0 ? unpacked[(y - 1) * stride + x] : 0;
            const corner = y > 0 && x >= bpp ? unpacked[(y - 1) * stride + x - bpp] : 0;
            const predictor = filter === 0 ? 0 : filter === 1 ? left : filter === 2 ? up : filter === 3 ? Math.floor((left + up) / 2) : paeth(left, up, corner);
            unpacked[y * stride + x] = (raw[y * (stride + 1) + 1 + x] + predictor) & 255;
        }
    }
    // 16-bit RGBA avoids losing differences in valid 16-bit source frames.
    const pixels = Buffer.alloc(width * height * 8), maximum = Math.pow(2, depth) - 1;
    function sample(y, position) {
        if (depth === 16) return unpacked.readUInt16BE(y * stride + position * 2);
        if (depth === 8) return unpacked[y * stride + position];
        const bit = position * depth;
        return unpacked[y * stride + (bit >> 3)] >> (8 - depth - (bit & 7)) & maximum;
    }
    const scale = value => Math.round(value * 65535 / maximum);
    for (let y = 0; y < height; y++) for (let x = 0; x < width; x++) {
        const offset = (y * width + x) * 8, index = x * channels;
        let r, g, b, alpha = 65535;
        if (type === 3) {
            const color = sample(y, index);
            if (color * 3 + 2 >= palette.length) throw Error('PNG palette index out of range');
            r = palette[color * 3] * 257; g = palette[color * 3 + 1] * 257; b = palette[color * 3 + 2] * 257;
            if (transparent && color < transparent.length) alpha = transparent[color] * 257;
        } else if (type === 0 || type === 4) {
            const gray = sample(y, index); r = g = b = scale(gray);
            if (type === 4) alpha = scale(sample(y, index + 1));
            else if (transparent) { if (transparent.length !== 2) throw Error('Invalid gray PNG transparency'); if (gray === transparent.readUInt16BE(0)) alpha = 0; }
        } else {
            const red = sample(y, index), green = sample(y, index + 1), blue = sample(y, index + 2);
            r = scale(red); g = scale(green); b = scale(blue);
            if (type === 6) alpha = scale(sample(y, index + 3));
            else if (transparent) { if (transparent.length !== 6) throw Error('Invalid RGB PNG transparency'); if (red === transparent.readUInt16BE(0) && green === transparent.readUInt16BE(2) && blue === transparent.readUInt16BE(4)) alpha = 0; }
        }
        if (!alpha) r = g = b = 0;
        pixels.writeUInt16BE(r, offset); pixels.writeUInt16BE(g, offset + 2); pixels.writeUInt16BE(b, offset + 4); pixels.writeUInt16BE(alpha, offset + 6);
    }
    return { width, height, pixels };
}

function animationMetadata(metadata, png, source, image, includeStatic = false) {
    const value = metadata.animation;
    if (!value || typeof value !== 'object' || Array.isArray(value)) throw Error('Missing animation object');
    const { width, height } = pngDimensions(png);
    const hasWidth = Object.hasOwn(value, 'width'), hasHeight = Object.hasOwn(value, 'height');
    let frameWidth, frameHeight;
    if (!hasWidth && !hasHeight) { frameWidth = width; frameHeight = width; }
    else if (hasWidth) { frameWidth = positive(value.width, 'frame width'); frameHeight = hasHeight ? positive(value.height, 'frame height') : height; }
    else { frameWidth = width; frameHeight = positive(value.height, 'frame height'); }
    if (width % frameWidth || height % frameHeight || frameWidth > width || frameHeight > height) throw Error('Frame dimensions do not divide PNG');
    const columns = width / frameWidth, rows = height / frameHeight, available = columns * rows;
    const ticks = Object.hasOwn(value, 'frametime') ? positive(value.frametime, 'frametime') : 1;
    if (Object.hasOwn(value, 'interpolate') && typeof value.interpolate !== 'boolean') throw Error('Invalid interpolate flag');
    let sourceFrames;
    if (Object.hasOwn(value, 'frames')) {
        if (!Array.isArray(value.frames) || !value.frames.length || value.frames.length > 100000) throw Error('Invalid frames array');
        sourceFrames = value.frames;
    } else sourceFrames = Array.from({ length: available }, (_, index) => index);
    const frames = sourceFrames.map(entry => {
        const object = typeof entry === 'object' && entry !== null && !Array.isArray(entry);
        const index = object ? entry.index : entry;
        if (!Number.isInteger(index) || index < 0 || index >= available) throw Error('Frame index outside PNG');
        const time = object && Object.hasOwn(entry, 'time') ? positive(entry.time, 'frame time') : ticks;
        return { index, timeMs: time * 50 };
    });
    const result = { image, width, height, frameWidth, frameHeight, columns, frames, interpolate: value.interpolate === true, source };
    const indices = new Set(frames.map(frame => frame.index));
    if (indices.size < 2) return includeStatic ? { ...result, animated: false } : null;
    const decoded = decodePng(png), frameHashes = new Set();
    for (const index of indices) {
        const frame = crypto.createHash('sha256');
        const x = index % columns * frameWidth, y = Math.floor(index / columns) * frameHeight;
        for (let row = 0; row < frameHeight; row++) {
            const start = ((y + row) * width + x) * 8;
            frame.update(decoded.pixels.subarray(start, start + frameWidth * 8));
        }
        frameHashes.add(frame.digest('hex'));
        if (frameHashes.size > 1) break;
    }
    if (frameHashes.size < 2) return includeStatic ? { ...result, animated: false } : null;
    return includeStatic ? { ...result, animated: true } : result;
}

function stableMetadata(value) {
    return JSON.stringify({ image: value.image, width: value.width, height: value.height, frameWidth: value.frameWidth, frameHeight: value.frameHeight, frames: value.frames, interpolate: value.interpolate });
}
function writeJson(file, value) {
    fs.mkdirSync(path.dirname(file), { recursive: true });
    const temporary = file + '.tmp-' + process.pid;
    fs.writeFileSync(temporary, JSON.stringify(value, null, 2) + '\n');
    fs.renameSync(temporary, file);
}

function pack(options = {}) {
    const mods = path.resolve(options.mods || DEFAULT_MODS), assets = path.resolve(options.assets || DEFAULT_ASSETS);
    const database = new DatabaseSync(path.join(assets, 'catalog.db'), { readOnly: true });
    const textures = new Map(database.prepare('SELECT key,image FROM textures').all().map(row => [row.key, row.image]));
    database.close();
    const stats = { jars: 0, metadata: 0, animations: 0, animatedTextureResources: 0, matchingResources: 0, staticMetadata: 0, rejected: 0, notIndexed: 0, differentCatalogImage: 0, newPngs: 0, conflicts: 0 };
    const rejected = [], conflicts = [], variants = new Map(), matchedResources = new Map();
    const jars = fs.readdirSync(mods).filter(name => name.toLowerCase().endsWith('.jar')).sort();
    for (const jar of jars) {
        stats.jars++;
        let bytes, entries;
        try { bytes = fs.readFileSync(path.join(mods, jar)); entries = readZipDirectory(bytes); }
        catch (error) { rejected.push({ jar, reason: String(error.message) }); stats.rejected++; continue; }
        for (const entry of entries.values()) {
            const match = RESOURCE_META.exec(entry.name);
            if (!match) continue;
            stats.metadata++;
            const resource = match[1] + ':' + match[2] + '/' + match[3];
            const expectedImage = textures.get(resource);
            if (!expectedImage) { stats.notIndexed++; continue; }
            try {
                const meta = JSON.parse(zipRead(bytes, entry, 4 * 1024 * 1024).toString('utf8').replace(/^\uFEFF/, ''));
                const png = zipRead(bytes, entries.get(entry.name.slice(0, -7)), 16 * 1024 * 1024);
                const image = hash(png);
                if (image !== expectedImage) { stats.differentCatalogImage++; continue; }
                stats.matchingResources++;
                const animation = animationMetadata(meta, png, resource, image, true);
                if (!animation.animated) stats.staticMetadata++;
                const signature = stableMetadata(animation);
                if (!variants.has(image)) variants.set(image, new Map());
                const bySignature = variants.get(image);
                if (!bySignature.has(signature)) bySignature.set(signature, { animation, sources: [] });
                bySignature.get(signature).sources.push({ resource, jar });
                if (animation.animated) {
                    const imageFile = path.join(assets, 'icons', image + '.png');
                    if (fs.existsSync(imageFile)) { if (hash(fs.readFileSync(imageFile)) !== image) throw Error('Existing catalog PNG hash mismatch'); }
                    else { fs.writeFileSync(imageFile, png, { flag: 'wx' }); stats.newPngs++; }
                    matchedResources.set(resource, image);
                }
            } catch (error) {
                stats.rejected++;
                rejected.push({ jar, resource, entry: entry.name, reason: String(error.message) });
            }
        }
    }
    const file = path.join(assets, 'animations.json');
    // Read at the last possible moment so presentation importers can maintain
    // their own map without being overwritten by a texture rescan.
    const existing = fs.existsSync(file) ? JSON.parse(fs.readFileSync(file, 'utf8')) : {};
    const byImage = {};
    for (const [image, value] of Object.entries(existing.byImage || {})) {
        if (!textures.has(value.source)) byImage[image] = value;
    }
    for (const [image, bySignature] of variants) {
        if (bySignature.size !== 1) {
            delete byImage[image];
            conflicts.push({ image, variants: [...bySignature.values()].map(value => ({ sources: value.sources, metadata: value.animation })) });
            continue;
        }
        const { animated, ...value } = [...bySignature.values()][0].animation;
        if (!animated) continue;
        if (byImage[image] && stableMetadata(byImage[image]) !== stableMetadata(value)) {
            conflicts.push({ image, variants: [{ sources: [{ resource: byImage[image].source }], metadata: byImage[image] }, { sources: [{ resource: value.source }], metadata: value }] });
            delete byImage[image];
        } else byImage[image] = value;
    }
    stats.animations = Object.keys(byImage).length;
    stats.animatedTextureResources = [...matchedResources.values()].filter(image => Object.hasOwn(byImage, image)).length;
    stats.conflicts = conflicts.length;
    writeJson(file, { ...existing, schema: 1, byImage, byPresentation: existing.byPresentation || {} });
    const manifestFile = path.join(assets, 'manifest.json');
    const manifest = JSON.parse(fs.readFileSync(manifestFile, 'utf8'));
    writeJson(manifestFile, { ...manifest, animations: stats.animations, animatedTextureResources: stats.animatedTextureResources, animationConflicts: stats.conflicts, animationSource: 'Validated GTNH 2.9.2 PNG mcmeta frame dimensions, sequence, timing and distinct pixels. Catalog/database and source PNGs unchanged.' });
    const report = { source: mods, assets, stats, rejected, conflicts };
    writeJson(options.report || path.join(PROJECT, 'build/android-native/animation-scan-report.json'), report);
    return report;
}

function selfTest() {
    const assert = require('node:assert/strict');
    function chunk(name, data) { const type = Buffer.from(name), out = Buffer.alloc(data.length + 12); out.writeUInt32BE(data.length); type.copy(out, 4); data.copy(out, 8); out.writeUInt32BE(zlib.crc32(Buffer.concat([type, data])), data.length + 8); return out; }
    function png(colors) {
        const header = Buffer.alloc(13); header.writeUInt32BE(1); header.writeUInt32BE(colors.length, 4); header[8] = 8; header[9] = 6;
        return Buffer.concat([PNG_SIGNATURE, chunk('IHDR', header), chunk('IDAT', zlib.deflateSync(Buffer.from(colors.flatMap(color => [0, ...color])))), chunk('IEND', Buffer.alloc(0))]);
    }
    const image = png([[255, 0, 0, 255], [0, 0, 255, 255]]);
    assert.equal(animationMetadata({ animation: {} }, image, 'test:frames', hash(image)).frames.length, 2);
    assert.deepEqual(animationMetadata({ animation: { frametime: 3, frames: [{ index: 1, time: 2 }, 0], interpolate: true } }, image, 'test:frames', hash(image)).frames, [{ index: 1, timeMs: 100 }, { index: 0, timeMs: 150 }]);
    assert.equal(animationMetadata({ animation: { frames: [0, 0] } }, image, 'test:frames', hash(image)), null);
    const identical = png([[255, 0, 0, 255], [255, 0, 0, 255]]);
    assert.equal(animationMetadata({ animation: {} }, identical, 'test:identical', hash(identical)), null);
    const transparent = png([[255, 0, 0, 0], [0, 0, 255, 0]]);
    assert.equal(animationMetadata({ animation: {} }, transparent, 'test:transparent', hash(transparent)), null);
    for (const animation of [{ frames: [2, 0] }, { frames: [] }, { frametime: 0 }, { frames: [{ index: 0, time: 0 }] }, { width: 2, height: 1 }, { interpolate: 'true' }]) assert.throws(() => animationMetadata({ animation }, image, 'test:invalid', hash(image)));
    assert.equal(animationMetadata({ animation: { width: 1, height: 1 } }, image, 'test:dimensions', hash(image)).frameHeight, 1);
    console.log('Animation parser checks passed: default sequence, 50ms ticks, per-frame time, duplicate/static/transparent frames, explicit dimensions and invalid metadata.');
}

module.exports = { pack, animationMetadata, decodePng, pngDimensions, readZipDirectory, zipRead };
if (require.main === module) {
    if (process.argv.includes('--self-test')) selfTest();
    else {
        const report = pack({ mods: process.argv[2], assets: process.argv[3], report: process.argv[4] });
        console.log(JSON.stringify(report.stats, null, 2));
    }
}
