/* Browser-only scenario calculator; no network requests or persisted inputs. */
(function () {
  'use strict';
  var form = document.getElementById('roi-form');
  var fields = ['visitors', 'conversion', 'order-value', 'uplift'].map(function (id) { return document.getElementById(id); });
  var outputs = ['additional-value', 'baseline-value', 'projected-value', 'additional-orders', 'projected-rate'].map(function (id) { return document.getElementById(id); });
  var money = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 });
  var number = new Intl.NumberFormat('en-US', { maximumFractionDigits: 2 });
  function update() {
    var valid = true;
    fields.forEach(function (field) {
      var ok = field.validity.valid && Number.isFinite(field.valueAsNumber);
      field.setAttribute('aria-invalid', String(!ok));
      if (!ok) valid = false;
    });
    document.getElementById('input-error').hidden = valid;
    if (!valid) {
      outputs.forEach(function (output) { output.textContent = '—'; });
      return;
    }
    var visitors = fields[0].valueAsNumber;
    var rate = fields[1].valueAsNumber / 100;
    var orderValue = fields[2].valueAsNumber;
    var uplift = fields[3].valueAsNumber / 100;
    var projectedRate = Math.min(1, rate * (1 + uplift));
    var orders = visitors * rate;
    var projectedOrders = visitors * projectedRate;
    var additionalOrders = projectedOrders - orders;
    outputs[0].textContent = money.format(additionalOrders * orderValue);
    outputs[1].textContent = money.format(orders * orderValue);
    outputs[2].textContent = money.format(projectedOrders * orderValue);
    outputs[3].textContent = number.format(additionalOrders);
    outputs[4].textContent = number.format(projectedRate * 100) + '%';
  }
  form.addEventListener('input', update);
  form.addEventListener('submit', function (event) { event.preventDefault(); update(); });
  update();
})();
