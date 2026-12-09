'use strict';
// Small admin tool for the relay owner.
//   node src/admin.js reports            list open reports
//   node src/admin.js done <reportId>    mark a report handled
//   node src/admin.js ban <name>         ban a player from Deflink
//   node src/admin.js unban <name>
const { open } = require('./db');
const { s } = open(process.env.DB_PATH || './data/deflink.db');
const [cmd, arg] = process.argv.slice(2);

const byName = (n) => {
  const u = s.findByName.get(String(n || '').toLowerCase());
  if (!u) { console.error(`No player called ${n}`); process.exit(1); }
  return u;
};

switch (cmd) {
  case 'reports': {
    const rows = s.openReports.all();
    if (!rows.length) console.log('No open reports.');
    for (const r of rows) {
      console.log(`#${r.id}  ${new Date(r.ts).toISOString()}  ${r.reporter_name} reported ${r.target_name}`);
      console.log(`   reason: ${r.reason || '(none)'}`);
      for (const line of JSON.parse(r.evidence)) console.log(`   | ${line}`);
    }
    break;
  }
  case 'done': s.handleReport.run(Number(arg)); console.log('Marked handled.'); break;
  case 'ban': { const u = byName(arg); s.setBanned.run(1, u.uuid); console.log(`Banned ${u.name}. They are kicked on their next login.`); break; }
  case 'unban': { const u = byName(arg); s.setBanned.run(0, u.uuid); console.log(`Unbanned ${u.name}.`); break; }
  default: console.log('Commands: reports | done <id> | ban <name> | unban <name>');
}
