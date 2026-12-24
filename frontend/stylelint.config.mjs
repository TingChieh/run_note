/** @type {import('stylelint').Config} */
export default {
  overrides: [{ files: ['**/*.svelte'], customSyntax: 'postcss-html' }],
  rules: {
    'declaration-property-value-allowed-list': {
      // The corner scale in app.css (docs/design-system/tokens.md): no literal sizes, no values in between.
      '/^border(-[a-z]+){0,2}-radius$/': [
        '0',
        '50%',
        'inherit',
        '/^((0|var\\(--radius-[a-z-]+\\)|calc\\(var\\(--radius-[a-z-]+\\) - 1px\\))( |$))+( ?!important)?$/',
      ],
      'font-size': ['/^var\\(--text-[a-z-]+\\)$/'],
      'font-weight': ['/^var\\(--weight-[a-z-]+\\)$/', 'inherit', 'normal', 'bold'],
      'letter-spacing': ['0', '/^var\\(--tracking-[a-z-]+\\)$/', 'inherit', 'normal'],
      'line-height': ['/^var\\(--line-height-[a-z-]+\\)$/', 'inherit', 'normal'],
    },
  },
};
