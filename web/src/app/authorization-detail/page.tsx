'use client';

import React, { Suspense, useCallback, useEffect, useRef, useState } from 'react';
import { useRouter, useSearchParams } from 'next/navigation';
import ProtectedRoute from '@/components/ProtectedRoute';
import { Input } from '@/components/ui';
import { useAuth } from '@/contexts/AuthContext';
import { authorizationDetailService } from '@/services/authorizationDetailService';
import {
  AuthorizationDetailAction,
  AuthorizationDetailView,
} from '@/types/authorization-detail';

// D-11: valor aprovado com duas casas em pt-BR (150,00).
const moneyFormat = new Intl.NumberFormat('pt-BR', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const isNumber = (value: unknown): value is number =>
  typeof value === 'number' && Number.isFinite(value);

// BR-4: o que falta fica em branco.
const formatMoney = (value?: number | null): string =>
  isNumber(value) ? moneyFormat.format(value) : '';
const formatText = (value?: string | null): string => value ?? '';

const FUNCTION_KEY = /^F(1[0-2]|[1-9])$/;
const GENERIC_ERROR_MESSAGE = 'Não foi possível concluir a operação. Tente novamente.';
const DETAIL_PATH = '/authorization-detail';

interface Selection {
  accountId?: string;
  authorizationKey?: string;
}

function ReadOnlyField({
  id,
  label,
  value,
  className,
  statusColor,
}: {
  id: string;
  label: string;
  value: string;
  className?: string;
  statusColor?: string;
}) {
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="text-sm font-medium leading-none">
        {label}
      </label>
      <Input id={id} value={value} readOnly className={className} data-color={statusColor} />
    </div>
  );
}

function AuthorizationDetailScreenView() {
  const router = useRouter();
  const searchParams = useSearchParams();
  const { logout } = useAuth();

  // A seleção vem do endereço (acesso direto permitido, BR-1). Cada parâmetro presente é enviado
  // ao api, mesmo quando o outro falta: é o api que decide entre a lista (nenhum dos dois) e a
  // mensagem de seleção não identificada (só um deles, ou inválido).
  const selection = useRef<Selection | null>(null);
  if (selection.current === null) {
    selection.current = {
      accountId: searchParams.get('account_id') ?? undefined,
      authorizationKey: searchParams.get('authorization_key') ?? undefined,
    };
  }
  // Só a resposta da última interação é aplicada.
  const lastRequest = useRef(0);
  // O ENTER de abertura sai uma única vez, também com o efeito duplo do StrictMode.
  const opened = useRef(false);

  const [message, setMessage] = useState('');
  const [messageIsError, setMessageIsError] = useState(false);
  const [authorization, setAuthorization] = useState<AuthorizationDetailView | undefined>();

  const interact = useCallback(
    async (action: AuthorizationDetailAction) => {
      const request = ++lastRequest.current;
      const current = selection.current ?? {};
      try {
        const { data: screen, status } = await authorizationDetailService.interact(
          action,
          current.accountId,
          current.authorizationKey
        );
        if (request !== lastRequest.current) return;

        // 401: a tela de login, pelo ProtectedRoute e pelo AuthContext.
        if (status === 401) {
          logout();
          return;
        }

        // Navegação (PF3 e abertura sem seleção): vai ao endereço recebido.
        if (screen.navigation?.url) {
          router.push(screen.navigation.url);
          return;
        }

        const failed = status >= 400 || Boolean(screen.error_code);

        // Só a mensagem muda; a autorização e a seleção ficam (AC-11, AC-16).
        if (screen.keep_display) {
          setMessage(screen.message || (failed ? GENERIC_ERROR_MESSAGE : ''));
          setMessageIsError(failed);
          return;
        }

        // Qualquer outro resultado substitui a mensagem e os dados.
        setMessage(screen.message || (failed ? GENERIC_ERROR_MESSAGE : ''));
        setMessageIsError(failed);
        setAuthorization(screen.authorization);

        // Nova chave (PF8): guarda a seleção e atualiza o endereço sem empilhar histórico.
        if (screen.authorization_key && screen.authorization_key !== current.authorizationKey) {
          const accountId = screen.account_id ?? current.accountId;
          selection.current = { accountId, authorizationKey: screen.authorization_key };
          const params = new URLSearchParams();
          if (accountId) params.set('account_id', accountId);
          params.set('authorization_key', screen.authorization_key);
          router.replace(`${DETAIL_PATH}?${params.toString()}`);
        }
      } catch {
        if (request !== lastRequest.current) return;
        setMessage(GENERIC_ERROR_MESSAGE);
        setMessageIsError(true);
      }
    },
    [logout, router]
  );

  // Ao abrir: ENTER, que lê a autorização selecionada ou, sem seleção, manda à lista.
  useEffect(() => {
    if (opened.current) return;
    opened.current = true;
    interact('ENTER');
  }, [interact]);

  // Enter e F1 a F12 capturadas na janela: Enter -> ENTER, F3 -> PF3, F5 -> PF5, F8 -> PF8, as demais -> PFn.
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      let action: AuthorizationDetailAction;
      if (event.key === 'Enter') {
        action = 'ENTER';
      } else if (FUNCTION_KEY.test(event.key)) {
        action = `P${event.key}` as AuthorizationDetailAction;
      } else {
        return;
      }
      event.preventDefault();
      if (event.repeat) return;
      interact(action);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [interact]);

  const approved = authorization?.approval_status_color === 'green';
  const statusClass = authorization
    ? approved
      ? 'text-green-700 font-semibold'
      : 'text-red-700 font-semibold'
    : '';

  return (
    <main className="min-h-screen bg-gray-50">
      <div className="container mx-auto max-w-3xl px-4 py-8 space-y-6">
        <h1 className="text-3xl font-bold text-gray-900">Detalhe da autorização</h1>

        <p className="text-sm text-gray-600">
          Enter atualiza a autorização. F3 volta à lista, F5 reporta ou remove a fraude e F8 mostra
          a próxima autorização da conta.
        </p>

        <div
          id="detail-message"
          role={messageIsError ? 'alert' : 'status'}
          aria-live={messageIsError ? 'assertive' : 'polite'}
          className={`min-h-6 text-sm font-medium ${
            messageIsError ? 'text-destructive' : 'text-gray-700'
          }`}
        >
          {message}
        </div>

        <section aria-labelledby="detail-title" className="space-y-3">
          <h2 id="detail-title" className="text-xl font-semibold text-gray-900">
            Autorização
          </h2>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            <ReadOnlyField
              id="auth-date"
              label="Data"
              value={formatText(authorization?.auth_date)}
            />
            <ReadOnlyField
              id="auth-status"
              label="Status"
              value={formatText(authorization?.approval_status)}
              className={statusClass}
              statusColor={authorization?.approval_status_color}
            />
            <ReadOnlyField
              id="auth-reason"
              label="Motivo"
              value={
                authorization
                  ? [authorization.reason_code, authorization.reason_description]
                      .filter(Boolean)
                      .join(' - ')
                  : ''
              }
            />
            <ReadOnlyField
              id="auth-approved-amount"
              label="Valor aprovado"
              value={formatMoney(authorization?.approved_amount)}
            />
            <ReadOnlyField
              id="auth-card-expiry"
              label="Validade do cartão"
              value={formatText(authorization?.card_expiry_date)}
            />
            <ReadOnlyField
              id="auth-fraud-status"
              label="Status de fraude"
              value={formatText(authorization?.fraud_status)}
            />
            <ReadOnlyField
              id="auth-fraud-report-date"
              label="Data do relato"
              value={formatText(authorization?.fraud_report_date)}
            />
          </div>
        </section>
      </div>
    </main>
  );
}

export default function AuthorizationDetailPage() {
  return (
    <ProtectedRoute>
      <Suspense fallback={null}>
        <AuthorizationDetailScreenView />
      </Suspense>
    </ProtectedRoute>
  );
}
