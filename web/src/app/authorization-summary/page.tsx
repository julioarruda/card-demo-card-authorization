'use client';

import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useRouter } from 'next/navigation';
import ProtectedRoute from '@/components/ProtectedRoute';
import { Button, Input } from '@/components/ui';
import { useAuth } from '@/contexts/AuthContext';
import { authorizationSummaryService } from '@/services/authorizationSummaryService';
import {
  AuthorizationSummaryAccessError,
  AuthorizationSummaryAccount,
  AuthorizationSummaryAction,
  AuthorizationSummaryCustomer,
  AuthorizationSummaryScreen,
  AuthorizationSummaryTotals,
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

interface ScreenData {
  customer?: AuthorizationSummaryCustomer;
  account?: AuthorizationSummaryAccount;
  summary?: AuthorizationSummaryTotals;
}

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
  // Só a resposta da última interação é aplicada.
  const lastRequest = useRef(0);

  const [accountId, setAccountId] = useState('');
  const [message, setMessage] = useState('');
  const [messageIsError, setMessageIsError] = useState(false);
  const [data, setData] = useState<ScreenData>({});
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    accountIdInput.current?.focus();
  }, []);

  const interact = useCallback(
    async (action: AuthorizationSummaryAction) => {
      const request = ++lastRequest.current;
      setLoading(true);
      try {
        const { data: body, status } = await authorizationSummaryService.interact({
          action,
          account_id: accountId,
        });
        if (request !== lastRequest.current) return;

        // 401: a tela de login, pelo ProtectedRoute e pelo AuthContext.
        if (status === 401) {
          logout();
          return;
        }

        const screen = body as AuthorizationSummaryScreen & Partial<AuthorizationSummaryAccessError>;

        // Navegação (PF3 e BACK_TO_MENU): vai ao endereço recebido, sem dados.
        if (screen.navigation?.url) {
          router.push(screen.navigation.url);
          return;
        }

        // Tecla sem função: só a mensagem muda; o ID e os dados ficam (AC-13).
        if (screen.error_code === 'invalid_key') {
          setMessage(screen.message || 'Tecla inválida.');
          setMessageIsError(true);
          return;
        }

        // Qualquer outro resultado substitui a mensagem e os dados (BR-8, AC-11).
        const failed = status >= 400;
        setMessage(screen.message || (failed ? GENERIC_ERROR_MESSAGE : ''));
        setMessageIsError(failed);
        setData({ customer: screen.customer, account: screen.account, summary: screen.summary });

        // Campo para correção: foco no campo, com o valor digitado mantido.
        if (screen.focus_field === 'account_id') {
          accountIdInput.current?.focus();
        }
      } catch {
        if (request !== lastRequest.current) return;
        setMessage(GENERIC_ERROR_MESSAGE);
        setMessageIsError(true);
        setData({});
      } finally {
        if (request === lastRequest.current) setLoading(false);
      }
    },
    [accountId, logout, router]
  );

  // F1 a F12 capturadas na janela: F3 -> PF3, as demais -> PFn.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (!FUNCTION_KEY.test(event.key)) return;
      event.preventDefault();
      if (event.repeat) return;
      interact(`P${event.key}` as AuthorizationSummaryAction);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [interact]);

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    interact('ENTER');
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
            <Button type="button" variant="outline" onClick={() => interact('BACK_TO_MENU')}>
              Voltar ao menu
            </Button>
          </div>
          <p className="text-sm text-gray-600">
            Enter consulta a conta. F3 ou &quot;Voltar ao menu&quot; volta ao menu principal.
          </p>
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
