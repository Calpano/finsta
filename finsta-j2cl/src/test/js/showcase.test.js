const { test } = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');

const target = path.join(__dirname, '../../../target');
require(path.join(target, 'js/showcase.js'));

test('the machine does in JavaScript what it does on the JVM', () => {
  assert.equal(globalThis.showcase(), fs.readFileSync(path.join(target, 'showcase-jvm.txt'), 'utf8'));
});
