'use client';

import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useRouter } from 'next/navigation';
import ProtectedRoute from '@/components/ProtectedRoute';
import { Button, Input } from '@/components/ui';
import { useAuth } from '@/contexts/AuthContext';
import { authorizationSummaryService } from '@/services/authorizationSummaryService';
import {
  AuthorizationListRow,
  AuthorizationRowSelection,
  AuthorizationSummaryAccessError,
  AuthorizationSummaryAccount,
  AuthorizationSummaryCustomer,
  AuthorizationSummaryInteraction,
  AuthorizationSummaryScreen,
  AuthorizationSummaryTotals,
  SelectedAuthorization,
} from '@/types/authorization-summary';

// D-11: valores com duas casas em pt-BR (5.000,00); contagens como inteiros.
const moneyFormat = new Intl.NumberFormat('pt-BR', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
const countFormat = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 });

const isNumber = (value: unknown): value is number =>
  typeof value === 'number' && Number.isFinite(value);

// BR-4: o que falta fica em branco, nunca 0.
const formatMoney = (value?: number | null): string =>
  isNumber(value) ? moneyFormat.format(value) : '';
const formatCount = (value?: number | null): string =>
  isNumber(value) ? countFormat.format(value) : '';
// D-11: ID da conta com 11 dígitos e ID do cliente com 9, com zeros à esquerda.
const formatId = (value: number | null | undefined, digits: number): string =>
  isNumber(value) ? String(value).padStart(digits, '0') : '';
const formatText = (value?: string | null): string => value ?? '';

const FUNCTION_KEY = /^F(1[0-2]|[1-9])$/;
const GENERIC_ERROR_MESSAGE = 'Não foi possível concluir a consulta. Tente novamente.';

// D-13 e BR-9: a tela mostra sempre cinco linhas; só as preenchidas têm o campo de seleção.
const ROW_NUMBERS = [1, 2, 3, 4, 5];
const emptyMarks = (): string[] => ROW_NUMBERS.map(() => '');

// D-11: o que a tela guarda no sessionStorage ao abrir o detalhe. A página /authorization-detail
// lê a seleção com a mesma chave; a volta (?resume=1) restaura o cabeçalho guardado.
const SELECTED_AUTHORIZATION_STORAGE_KEY = 'authorization-summary.selected-authorization';
const HEADER_STORAGE_KEY = 'authorization-summary.header';

interface ScreenData {
  customer?: AuthorizationSummaryCustomer;
  account?: AuthorizationSummaryAccount;
  summary?: AuthorizationSummaryTotals;
}

interface StoredHeader extends ScreenData {
  account_id?: string;
}

const saveToSession = (key: string, value: unknown) => {
  try {
    window.sessionStorage.setItem(key, JSON.stringify(value));
  } catch {
    // Sem sessionStorage a navegação continua; a volta só não restaura o cabeçalho.
  }
};

const readStoredHeader = (): StoredHeader | null => {
  try {
    const raw = window.sessionStorage.getItem(HEADER_STORAGE_KEY);
    const parsed: unknown = raw ? JSON.parse(raw) : null;
    return parsed && typeof parsed === 'object' ? (parsed as StoredHeader) : null;
  } catch {
    return null;
  }
};

function ReadOnlyField({ id, label, value }: { id: string; label: string; value: string }) {
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="text-sm font-medium leading-none">
        {label}
      </label>
      <Input id={id} value={value} readOnly />
    </div>
  );
}

function AuthorizationSummaryScreenView() {
  const router = useRouter();
  const { logout } = useAuth();
  const accountIdInput = useRef<HTMLInputElement>(null);
  // Uma interação por vez (D-15): enquanto há pedido em curso, teclas e ENTER são ignorados.
  const busy = useRef(false);
  const opened = useRef(false);

  const [accountId, setAccountId] = useState('');
  const [message, setMessage] = useState('');
  const [messageIsError, setMessageIsError] = useState(false);
  const [data, setData] = useState<ScreenData>({});
  const [rows, setRows] = useState<AuthorizationListRow[]>([]);
  const [pageNumber, setPageNumber] = useState<number | null>(null);
  const [marks, setMarks] = useState<string[]>(emptyMarks);
  const [loading, setLoading] = useState(false);

  // O cabeçalho exibido, para guardá-lo no sessionStorage ao abrir o detalhe.
  const shown = useRef<StoredHeader>({});
  useEffect(() => {
    shown.current = { account_id: accountId, ...data };
  }, [accountId, data]);

  const clearList = useCallback(() => {
    setRows([]);
    setPageNumber(null);
    setMarks(emptyMarks());
  }, []);

  const send = useCallback(
    async (interaction: AuthorizationSummaryInteraction) => {
      if (busy.current) return;
      busy.current = true;
      setLoading(true);
      // ENTER sem linha marcada é a consulta da conta (007); as demais interações só mexem na lista.
      const isConsult = interaction.action === 'ENTER' && !interaction.selections?.length;
      try {
        const { data: body, status } = await authorizationSummaryService.interact(interaction);

        // 401: a tela de login, pelo ProtectedRoute e pelo AuthContext.
        if (status === 401) {
          logout();
          return;
        }

        const screen = body as AuthorizationSummaryScreen & Partial<AuthorizationSummaryAccessError>;

        // Navegação: o detalhe guarda a seleção e o cabeçalho (D-11); o menu vai sem dados.
        if (screen.navigation?.url) {
          if (screen.navigation.target === 'authorization_detail') {
            if (screen.selected_authorization) {
              saveToSession(
                SELECTED_AUTHORIZATION_STORAGE_KEY,
                screen.selected_authorization satisfies SelectedAuthorization
              );
            }
            saveToSession(HEADER_STORAGE_KEY, {
              ...shown.current,
              account_id: screen.account_id || shown.current.account_id,
            });
          }
          router.push(screen.navigation.url);
          return;
        }

        const failed = status >= 400;
        const text = screen.message || (failed ? GENERIC_ERROR_MESSAGE : '');
        setMessage(text);
        setMessageIsError(failed);

        if (isConsult) {
          // Consulta: substitui o cabeçalho e as linhas, como na 007 (BR-8, AC-11).
          setData({ customer: screen.customer, account: screen.account, summary: screen.summary });
          setRows(screen.authorization_list?.rows ?? []);
          setPageNumber(screen.authorization_list?.page_number ?? null);
          setMarks(emptyMarks());
        } else {
          // Nas demais interações o ID vindo do api (conta exibida) volta ao campo.
          if (screen.account_id) setAccountId(screen.account_id);
          if (screen.authorization_list) {
            // Página nova: troca só as linhas e limpa as marcas.
            setRows(screen.authorization_list.rows ?? []);
            setPageNumber(screen.authorization_list.page_number);
            setMarks(emptyMarks());
          } else if (screen.error_code === 'authorization_list_unavailable') {
            // Falha ao ler a lista: sem linhas selecionáveis, cabeçalho mantido (AC-15).
            clearList();
          }
          // Avisos, teclas inválidas e seleções recusadas: só a mensagem.
        }

        // Campo para correção: foco no campo, com o valor digitado mantido.
        if (screen.focus_field === 'account_id') {
          accountIdInput.current?.focus();
        }
      } catch {
        setMessage(GENERIC_ERROR_MESSAGE);
        setMessageIsError(true);
        if (isConsult) {
          setData({});
          clearList();
        }
      } finally {
        busy.current = false;
        setLoading(false);
      }
    },
    [clearList, logout, router]
  );

  // Abertura (D-15): OPEN_SCREEN; na volta do detalhe (?resume=1), o cabeçalho guardado e
  // RETURN_FROM_DETAIL, sem consultar de novo a conta e o resumo (AC-18).
  useEffect(() => {
    accountIdInput.current?.focus();
    if (opened.current) return;
    opened.current = true;
    const resume = new URLSearchParams(window.location.search).get('resume') === '1';
    if (!resume) {
      send({ action: 'OPEN_SCREEN' });
      return;
    }
    const header = readStoredHeader();
    const restoredId = header?.account_id ?? '';
    if (header) {
      setAccountId(restoredId);
      setData({ customer: header.customer, account: header.account, summary: header.summary });
    }
    send({ action: 'RETURN_FROM_DETAIL', account_id: restoredId });
  }, [send]);

  const interact = useCallback(
    (action: AuthorizationSummaryInteraction['action']) => {
      const interaction: AuthorizationSummaryInteraction = { action, account_id: accountId };
      if (action === 'ENTER') {
        // Só as linhas com marca não vazia vão em selections (D-15).
        const selections: AuthorizationRowSelection[] = [];
        rows.forEach((row) => {
          const value = marks[row.row_number - 1] ?? '';
          if (value.trim() !== '') {
            selections.push({
              row: String(row.row_number),
              value,
              authorization_key: row.authorization_key,
            });
          }
        });
        if (selections.length > 0) interaction.selections = selections;
      }
      send(interaction);
    },
    [accountId, marks, rows, send]
  );

  // F1 a F12 capturadas na janela: F3 -> PF3, as demais -> PFn.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (!FUNCTION_KEY.test(event.key)) return;
      event.preventDefault();
      if (event.repeat) return;
      interact(`P${event.key}` as AuthorizationSummaryInteraction['action']);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [interact]);

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    interact('ENTER');
  };

  const handleMark = (rowNumber: number, value: string) => {
    setMarks((current) => current.map((mark, index) => (index === rowNumber - 1 ? value : mark)));
  };

  const { customer, account, summary } = data;

  return (
    <main className="min-h-screen bg-gray-50">
      <div className="container mx-auto max-w-3xl px-4 py-8 space-y-6">
        <h1 className="text-3xl font-bold text-gray-900">
          Consulta de conta e resumo de autorizações
        </h1>

        <form onSubmit={handleSubmit} className="space-y-3" noValidate>
          <div className="space-y-1">
            <label htmlFor="account-id" className="text-sm font-medium leading-none">
              ID da conta
            </label>
            <Input
              id="account-id"
              ref={accountIdInput}
              type="text"
              inputMode="numeric"
              autoComplete="off"
              value={accountId}
              onChange={(event) => setAccountId(event.target.value)}
              aria-describedby="summary-message"
              aria-invalid={messageIsError ? true : undefined}
            />
          </div>
          <div className="flex flex-wrap gap-3">
            <Button type="submit" disabled={loading}>
              Consultar
            </Button>
            {/* BR-9: sempre renderizado, fora de qualquer condição. */}
            <Button
              type="button"
              variant="outline"
              disabled={loading}
              onClick={() => interact('BACK_TO_MENU')}
            >
              Voltar ao menu
            </Button>
          </div>
          <p className="text-sm text-gray-600">
            Enter consulta a conta. F7 volta e F8 avança na lista. S + Enter abre o detalhe da
            autorização marcada. F3 ou &quot;Voltar ao menu&quot; volta ao menu principal.
          </p>

          <section aria-labelledby="list-title" className="space-y-2">
            <h2 id="list-title" className="text-xl font-semibold text-gray-900">
              Autorizações pendentes{pageNumber ? ` (página ${pageNumber})` : ''}
            </h2>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-gray-300">
                    <th scope="col" className="px-2 py-1">
                      Seleção
                    </th>
                    <th scope="col" className="px-2 py-1">
                      ID da transação
                    </th>
                    <th scope="col" className="px-2 py-1">
                      Data
                    </th>
                    <th scope="col" className="px-2 py-1">
                      Hora
                    </th>
                    <th scope="col" className="px-2 py-1">
                      Tipo
                    </th>
                    <th scope="col" className="px-2 py-1">
                      A/D
                    </th>
                    <th scope="col" className="px-2 py-1">
                      Correspondência
                    </th>
                    <th scope="col" className="px-2 py-1 text-right">
                      Valor
                    </th>
                  </tr>
                </thead>
                <tbody>
                  {ROW_NUMBERS.map((rowNumber) => {
                    const row = rows.find((item) => item.row_number === rowNumber);
                    return (
                      <tr key={rowNumber} className="h-10 border-b border-gray-200">
                        <td className="px-2 py-1">
                          {row ? (
                            <input
                              type="text"
                              maxLength={1}
                              autoComplete="off"
                              aria-label={`Seleção da linha ${rowNumber}`}
                              value={marks[rowNumber - 1] ?? ''}
                              onChange={(event) => handleMark(rowNumber, event.target.value)}
                              className="h-8 w-10 rounded-md border border-border bg-background px-2 text-center text-sm uppercase focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                            />
                          ) : null}
                        </td>
                        <td className="px-2 py-1">{formatText(row?.transaction_id)}</td>
                        <td className="px-2 py-1">{formatText(row?.original_date)}</td>
                        <td className="px-2 py-1">{formatText(row?.original_time)}</td>
                        <td className="px-2 py-1">{formatText(row?.auth_type)}</td>
                        <td className="px-2 py-1">{formatText(row?.approval_status)}</td>
                        <td className="px-2 py-1">{formatText(row?.match_status)}</td>
                        <td className="px-2 py-1 text-right">{formatText(row?.approved_amount)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </section>
        </form>

        <div
          id="summary-message"
          role={messageIsError ? 'alert' : 'status'}
          aria-live={messageIsError ? 'assertive' : 'polite'}
          className={`min-h-6 text-sm font-medium ${
            messageIsError ? 'text-destructive' : 'text-gray-700'
          }`}
        >
          {message}
        </div>

        <section aria-labelledby="customer-title" className="space-y-3">
          <h2 id="customer-title" className="text-xl font-semibold text-gray-900">
            Cliente
          </h2>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            <ReadOnlyField
              id="customer-id"
              label="ID do cliente"
              value={formatId(customer?.customer_id, 9)}
            />
            <ReadOnlyField id="customer-name" label="Nome" value={formatText(customer?.name)} />
            <ReadOnlyField
              id="customer-address-1"
              label="Endereço (linha 1)"
              value={formatText(customer?.address_line_1)}
            />
            <ReadOnlyField
              id="customer-address-2"
              label="Endereço (linha 2)"
              value={formatText(customer?.address_line_2)}
            />
            <ReadOnlyField id="customer-phone" label="Telefone" value={formatText(customer?.phone)} />
          </div>
        </section>

        <section aria-labelledby="account-title" className="space-y-3">
          <h2 id="account-title" className="text-xl font-semibold text-gray-900">
            Conta
          </h2>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            <ReadOnlyField
              id="account-number"
              label="ID da conta consultada"
              value={formatId(account?.account_id, 11)}
            />
            <ReadOnlyField
              id="account-credit-limit"
              label="Limite de crédito"
              value={formatMoney(account?.credit_limit)}
            />
            <ReadOnlyField
              id="account-cash-credit-limit"
              label="Limite de crédito de saque"
              value={formatMoney(account?.cash_credit_limit)}
            />
          </div>
        </section>

        <section aria-labelledby="summary-title" className="space-y-3">
          <h2 id="summary-title" className="text-xl font-semibold text-gray-900">
            Resumo de autorizações pendentes
          </h2>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            <ReadOnlyField
              id="summary-approved-count"
              label="Autorizações aprovadas"
              value={formatCount(summary?.approved_auth_count)}
            />
            <ReadOnlyField
              id="summary-approved-amount"
              label="Valor aprovado"
              value={formatMoney(summary?.approved_auth_amount)}
            />
            <ReadOnlyField
              id="summary-declined-count"
              label="Autorizações recusadas"
              value={formatCount(summary?.declined_auth_count)}
            />
            <ReadOnlyField
              id="summary-declined-amount"
              label="Valor recusado"
              value={formatMoney(summary?.declined_auth_amount)}
            />
            <ReadOnlyField
              id="summary-credit-balance"
              label="Saldo de crédito"
              value={formatMoney(summary?.credit_balance)}
            />
            <ReadOnlyField
              id="summary-cash-balance"
              label="Saldo de saque"
              value={formatMoney(summary?.cash_balance)}
            />
          </div>
        </section>
      </div>
    </main>
  );
}

export default function AuthorizationSummaryPage() {
  return (
    <ProtectedRoute>
      <AuthorizationSummaryScreenView />
    </ProtectedRoute>
  );
}
