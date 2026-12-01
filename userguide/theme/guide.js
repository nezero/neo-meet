// Neo Meet user guide: mobile menu and offline full-text search (index in search-index.js).
(function () {
  "use strict";

  // --- Mobile menu ------------------------------------------------------------------------
  var menuButton = document.querySelector(".menu-button");
  if (menuButton) {
    menuButton.addEventListener("click", function () {
      var open = document.body.classList.toggle("nav-open");
      menuButton.setAttribute("aria-expanded", String(open));
    });
  }

  // --- Search -----------------------------------------------------------------------------
  var input = document.getElementById("search");
  var list = document.getElementById("search-results");
  var index = window.NEO_GUIDE_INDEX || [];
  if (!input || !list) return;

  var selected = -1;

  function escapeHtml(s) {
    return s.replace(/[&<>"]/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c];
    });
  }

  function highlight(text, terms) {
    var html = escapeHtml(text);
    terms.forEach(function (t) {
      var re = new RegExp("(" + t.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + ")", "gi");
      html = html.replace(re, "<mark>$1</mark>");
    });
    return html;
  }

  function snippet(text, terms) {
    var lower = text.toLowerCase();
    var at = -1;
    for (var i = 0; i < terms.length && at < 0; i++) at = lower.indexOf(terms[i]);
    if (at < 0) return text.slice(0, 120) + (text.length > 120 ? "…" : "");
    var start = Math.max(0, at - 50);
    var end = Math.min(text.length, at + 90);
    return (start > 0 ? "…" : "") + text.slice(start, end) + (end < text.length ? "…" : "");
  }

  function search(query) {
    var terms = query.toLowerCase().split(/\s+/).filter(function (t) { return t.length > 0; });
    if (!terms.length) return [];
    var results = [];
    index.forEach(function (page) {
      var title = page.title.toLowerCase();
      var text = page.text.toLowerCase();
      var score = 0;
      var allFound = terms.every(function (t) {
        var found = false;
        if (title.indexOf(t) >= 0) { score += 10; found = true; }
        page.headings.forEach(function (h) { if (h.text.toLowerCase().indexOf(t) >= 0) { score += 4; found = true; } });
        var count = text.split(t).length - 1;
        if (count > 0) { score += Math.min(count, 5); found = true; }
        return found;
      });
      if (!allFound) return;
      var heading = null;
      page.headings.some(function (h) {
        var ht = h.text.toLowerCase();
        if (terms.some(function (t) { return ht.indexOf(t) >= 0; })) { heading = h; return true; }
        return false;
      });
      results.push({ page: page, heading: heading, score: score, terms: terms });
    });
    results.sort(function (a, b) { return b.score - a.score; });
    return results.slice(0, 8);
  }

  function render(query) {
    var results = search(query);
    selected = results.length ? 0 : -1;
    if (!query.trim()) { list.hidden = true; list.innerHTML = ""; return; }
    if (!results.length) {
      list.innerHTML = '<li class="r-empty">No results for “' + escapeHtml(query) + '”</li>';
    } else {
      list.innerHTML = results.map(function (r, i) {
        var url = r.page.url + (r.heading ? "#" + r.heading.id : "");
        var section = r.heading ? ' <span class="r-section">› ' + highlight(r.heading.text, r.terms) + "</span>" : "";
        return '<li><a role="option" href="' + url + '" aria-selected="' + (i === 0) + '">' +
          '<span class="r-title">' + highlight(r.page.title, r.terms) + "</span>" + section +
          '<span class="r-snippet">' + highlight(snippet(r.page.text, r.terms), r.terms) + "</span></a></li>";
      }).join("");
    }
    list.hidden = false;
  }

  function move(delta) {
    var links = list.querySelectorAll("a");
    if (!links.length) return;
    selected = (selected + delta + links.length) % links.length;
    links.forEach(function (a, i) { a.setAttribute("aria-selected", String(i === selected)); });
    links[selected].scrollIntoView({ block: "nearest" });
  }

  input.addEventListener("input", function () { render(input.value); });
  input.addEventListener("keydown", function (e) {
    if (e.key === "ArrowDown") { e.preventDefault(); move(1); }
    else if (e.key === "ArrowUp") { e.preventDefault(); move(-1); }
    else if (e.key === "Enter") {
      var links = list.querySelectorAll("a");
      if (links[selected]) window.location.href = links[selected].getAttribute("href");
    } else if (e.key === "Escape") { input.value = ""; render(""); input.blur(); }
  });
  input.addEventListener("focus", function () { if (input.value) render(input.value); });
  document.addEventListener("click", function (e) {
    if (!e.target.closest || !e.target.closest(".search")) list.hidden = true;
  });
  document.addEventListener("keydown", function (e) {
    var typing = /^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement.tagName);
    if (e.key === "/" && !typing) { e.preventDefault(); input.focus(); }
  });
})();
