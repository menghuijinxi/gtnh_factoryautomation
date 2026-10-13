// Verify the shipped formatter without converting exact server quantity strings to Number.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const context = {window: {}};
vm.runInNewContext(fs.readFileSync(path.join(__dirname, '../port-probe/src/main/resources/webaccount/numbers.js'), 'utf8'), context);
const {full, quantity} = context.window.webNumbers;
const cases = [
  ['0', '0', '0'],
  ['9999', '9999', '9999'],
  ['10000', '1.0万', '1,0000'],
  ['12234', '1.2万', '1,2234'],
  ['12500', '1.3万', '1,2500'],
  ['99994999', '9999.5万', '9999,4999'],
  ['99999499', '9999.9万', '9999,9499'],
  ['99999500', '1.0亿', '9999,9500'],
  ['120000000', '1.2亿', '1,2000,0000'],
  ['1200000000000', '1.2万亿', '1,2000,0000,0000'],
  ['12000000000000000', '1.2亿亿', '1,2000,0000,0000,0000'],
  ['9223372036854775807', '922.3亿亿', '922,3372,0368,5477,5807'],
  ['123456789012345678901', '1,2345.7亿亿', '1,2345,6789,0123,4567,8901'],
  ['-12234', '-1.2万', '-1,2234'],
  ['12345.6789', '1.2万', '1,2345.6789'],
  ['99999500.001', '1.0亿', '9999,9500.001'],
  ['+00012234', '1.2万', '1,2234'],
  ['-0', '0', '0'],
  [9223372036854775807n, '922.3亿亿', '922,3372,0368,5477,5807'],
  [undefined, '0', '0'],
  [null, '0', '0']
];
for (const [input, abbreviated, exact] of cases) {
  assert.equal(quantity(input), abbreviated, 'quantity: ' + input);
  assert.equal(full(input), exact, 'full: ' + input);
}
assert.equal(full('123456789.0123'), '1,2345,6789.0123');
assert.equal(full('无数据'), '无数据');
console.log(`${cases.length} quantity and exact-value cases passed.`);
