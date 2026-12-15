// votingNew.js — форма создания голосования: не больше трёх кандидатов, тип «снятие» без выбора
(function () {
  var form = document.getElementById('vForm');
  if (!form) { return; }
  var box = document.getElementById('candidateBox');
  var note = document.getElementById('removalNote');
  var boxes = form.querySelectorAll('input[name="candidateIds"]');

  function sync() {
    var type = form.querySelector('input[name="type"]:checked').value;
    var removal = type === 'STAROSTA_REMOVAL';
    box.hidden = removal;
    note.hidden = !removal;
    boxes.forEach(function (b) { b.disabled = removal; if (removal) { b.checked = false; } });
    if (!removal) { limit(); }
  }

  function limit() {
    var checked = form.querySelectorAll('input[name="candidateIds"]:checked').length;
    boxes.forEach(function (b) { b.disabled = checked >= 3 && !b.checked; });
  }

  form.querySelectorAll('input[name="type"]').forEach(function (r) { r.addEventListener('change', sync); });
  boxes.forEach(function (b) { b.addEventListener('change', limit); });
  sync();
})();