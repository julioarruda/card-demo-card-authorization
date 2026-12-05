'use client';

import React, { useEffect, useState } from 'react';
import { useRouter } from 'next/navigation';
import ProtectedRoute from '@/components/ProtectedRoute';
import { Button, Input } from '@/components/ui';
import { SelectedAuthorization } from '@/types/authorization-summary';

// Chave do sessionStorage em que a tela de resumo guarda a autorização escolhida
// (JSON de SelectedAuthorization). Deve ser a mesma que a tela de resumo grava.
const SELECTED_AUTHORIZATION_KEY = 'authorization-summary.selected-authorization';

const SUMMARY_URL = '/authorization-summary';
// D-11: a volta pede à tela de resumo que restaure o cabeçalho e releia a página atual.
const SUMMARY_RESUME_URL = '/authorization-summary?resume=1';

// D-11: ID da conta com 11 dígitos, com zeros à esquerda.
const formatAccountId = (value: number): string => String(value).padStart(11, '0');

// Seleção ausente, JSON inválido ou campo faltando valem como "sem seleção".
function readSelection(): SelectedAuthorization | null {
  try {
    const raw = window.sessionStorage.getItem(SELECTED_AUTHORIZATION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<SelectedAuthorization> | null;
    if (
      parsed &&
      typeof parsed.account_id === 'number' &&
      Number.isFinite(parsed.account_id) &&
      typeof parsed.authorization_key === 'string' &&
      parsed.authorization_key !== '' &&
      typeof parsed.transaction_id === 'string' &&
      parsed.transaction_id !== ''
    ) {
      return {
        account_id: parsed.account_id,
        authorization_key: parsed.authorization_key,
        transaction_id: parsed.transaction_id,
      };
    }
    return null;
  } catch {
    return null;
  }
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

function AuthorizationDetailView() {
  const router = useRouter();
  const [selection, setSelection] = useState<SelectedAuthorization | null>(null);

  // sessionStorage só existe no navegador: lido no efeito. Sem seleção, volta à consulta.
  useEffect(() => {
    const stored = readSelection();
    if (stored) {
      setSelection(stored);
    } else {
      router.replace(SUMMARY_URL);
    }
  }, [router]);

  if (!selection) return null;

  return (
    <main className="min-h-screen bg-gray-50">
      <div className="container mx-auto max-w-3xl px-4 py-8 space-y-6">
        <h1 className="text-3xl font-bold text-gray-900">Detalhe da autorização</h1>

        <div role="note" className="text-sm font-medium text-gray-700">
          Página provisória: o detalhe completo da autorização ainda não está disponível. Esta tela
          mostra apenas a identificação da autorização escolhida.
        </div>

        <section aria-labelledby="selected-authorization-title" className="space-y-3">
          <h2 id="selected-authorization-title" className="text-xl font-semibold text-gray-900">
            Autorização escolhida
          </h2>
          <div className="grid grid-cols-1 gap-3 md:grid-cols-2">
            <ReadOnlyField
              id="detail-account-id"
              label="ID da conta"
              value={formatAccountId(selection.account_id)}
            />
            <ReadOnlyField
              id="detail-authorization-key"
              label="Chave da autorização"
              value={selection.authorization_key}
            />
            <ReadOnlyField
              id="detail-transaction-id"
              label="ID da transação"
              value={selection.transaction_id}
            />
          </div>
        </section>

        <div className="flex flex-wrap gap-3">
          <Button type="button" onClick={() => router.push(SUMMARY_RESUME_URL)}>
            Voltar à lista
          </Button>
        </div>
      </div>
    </main>
  );
}

export default function AuthorizationDetailPage() {
  return (
    <ProtectedRoute>
      <AuthorizationDetailView />
    </ProtectedRoute>
  );
}
