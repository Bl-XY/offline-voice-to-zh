import { build } from 'esbuild'
import { readFileSync } from 'node:fs'

// Embed everything including the font and attribution. The WebView never needs a CDN.
const licenses = ['glisse', 'react', 'react-dom', 'scheduler', 'lucide-react', '@fontsource-variable/inter']
  .map(name => name + '\n' + readFileSync('node_modules/' + name + '/LICENSE', 'utf8')).join('\n\n')
await build({
  entryPoints: ['App.jsx'], bundle: true, minify: true, charset: 'utf8', target: 'chrome92',
  outfile: '../app/src/main/assets/voice-ui.js',
  define: {'process.env.NODE_ENV': '"production"'}, legalComments: 'none',
  loader: {'.woff2': 'dataurl', '.png': 'dataurl', '.css': 'text'},
  footer: {js: '/*!\n' + licenses.replaceAll('*/', '* /') + '\n*/'}
})
