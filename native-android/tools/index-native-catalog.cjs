const fs=require('node:fs'),path=require('node:path');const {DatabaseSync}=require('node:sqlite');
const root='D:/MCFUWUQI/gtnh_factoryautomation/native-android/app/src/main/assets/catalog';
const file=path.join(root,'catalog.db');if(fs.existsSync(file))throw Error('Catalog database already exists');
const db=new DatabaseSync(file);db.exec('PRAGMA journal_mode=DELETE; CREATE TABLE items(key TEXT PRIMARY KEY,name TEXT NOT NULL,description TEXT NOT NULL,image TEXT NOT NULL,groupName TEXT NOT NULL); CREATE TABLE textures(key TEXT PRIMARY KEY,name TEXT NOT NULL,description TEXT NOT NULL,image TEXT NOT NULL,groupName TEXT NOT NULL);');
for(const [table,name] of [['items','catalog.json'],['textures','textures.json']]){
 const rows=JSON.parse(fs.readFileSync(path.join(root,name),'utf8'));const insert=db.prepare(`INSERT INTO ${table} VALUES(?,?,?,?,?)`);db.exec('BEGIN');for(const r of rows)insert.run(r.key,r.name,JSON.stringify(r.description||[]),r.image||'',r.groupName||'');db.exec('COMMIT');
 console.log(table+': '+rows.length);
}
db.exec('CREATE INDEX item_names ON items(name); CREATE INDEX texture_names ON textures(name); VACUUM');db.close();
for(const name of ['catalog.json','textures.json'])fs.renameSync(path.join(root,name),path.join('D:/MCFUWUQI/.tools/native-icon-export',name));
console.log('SQLite catalog bytes: '+fs.statSync(file).size);
