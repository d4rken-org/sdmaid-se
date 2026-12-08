(() => {
  // <h2 id="manage-storage"><a class="anchor" href="#manage-storage">Manage Storage</a></h2>
  document.querySelectorAll('main :is(h2, h3, h4, h5, h6)[id]').forEach(heading => {
    const link = document.createElement('a');
    link.className = 'anchor';
    link.href = `#${heading.id}`;
    link.append(...heading.childNodes);
    heading.append(link);
  });
})();
