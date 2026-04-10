/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,ts,jsx,tsx}'],
  theme: {
    extend: {
      colors: {
        mailchimp: {
          yellow: '#FFE01B',
          dark: '#241C15',
          cavendish: '#F6EB61',
          peppercorn: '#403D3A',
          jasmine: '#EFDD6B',
          parsnip: '#F2E8C4',
          coconut: '#FFFDF6',
        },
      },
    },
  },
  plugins: [],
}
