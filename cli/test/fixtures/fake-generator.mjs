// Stands in for the WebAssembly package in the tests. The document "fail" fails, and the files show what it was given.
export async function loadGenerator() {
  console.log('noise the module prints');
  return {
    close() {},
    async generate(document, language, options) {
      if (document.trim() === 'fail') throw new Error('The document cannot be read');
      return {
        'options.json': JSON.stringify(options),
        'README.md': `${language} ${document.trim()}\n`,
        'src/client.txt': 'client\n',
      };
    },
    languages: ['go', 'python'],
  };
}
