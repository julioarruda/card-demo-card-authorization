import Link from 'next/link';

// Página substituta do menu principal da Security & Navigation (D-9).
// Provisória: quando o menu real existir, muda só a variável MAIN_MENU_URL do api.
export default function MainMenuPage() {
  return (
    <main className="min-h-screen bg-gray-50">
      <div className="container mx-auto max-w-3xl px-4 py-12 space-y-6">
        <h1 className="text-3xl font-bold text-gray-900">Menu principal</h1>
        <p role="note" className="text-sm text-gray-600">
          Esta página é provisória. Ela substitui o menu principal da Security &amp; Navigation
          enquanto ele não existe.
        </p>
        <nav aria-label="Atalhos">
          <ul className="space-y-2">
            <li>
              <Link
                href="/authorization-summary"
                className="inline-flex h-10 items-center justify-center rounded-md bg-primary px-4 font-medium text-primary-foreground hover:bg-primary/90 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2"
              >
                Consulta de conta e resumo de autorizações
              </Link>
            </li>
          </ul>
        </nav>
      </div>
    </main>
  );
}
