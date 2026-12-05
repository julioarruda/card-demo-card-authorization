// Tipos da operação interact-authorization-detail (API-1 da 009).
// Espelham os DTOs do api: nomes em snake_case e campo sem valor omitido (opcional).

export type AuthorizationDetailAction =
  | 'ENTER'
  | 'PF1'
  | 'PF2'
  | 'PF3'
  | 'PF4'
  | 'PF5'
  | 'PF6'
  | 'PF7'
  | 'PF8'
  | 'PF9'
  | 'PF10'
  | 'PF11'
  | 'PF12';

export interface AuthorizationDetailInteraction {
  action: AuthorizationDetailAction;
  // ID da conta como recebido da lista ou do endereço; ausente junto com authorization_key = sem seleção.
  account_id?: string;
  // Data e hora da autorização, AAAAMMDDHHMMSSmmm (17 dígitos).
  authorization_key?: string;
}

export interface DetailNavigation {
  target: 'pending_authorization_list';
  url: string;
}

export type AuthorizationDetailApprovalStatus = 'A' | 'D';
export type AuthorizationDetailApprovalStatusColor = 'green' | 'red';
export type AuthorizationDetailFraudStatus = 'F' | 'R';

// Os dados exibidos da autorização selecionada.
export interface AuthorizationDetailView {
  // MM/DD/AA
  auth_date: string;
  approval_status: AuthorizationDetailApprovalStatus;
  approval_status_color: AuthorizationDetailApprovalStatusColor;
  reason_code: string;
  reason_description: string;
  // Decimal com duas casas, por exemplo 150.00.
  approved_amount: number;
  card_expiry_date?: string;
  fraud_status?: AuthorizationDetailFraudStatus;
  // MM/DD/AA; presente só com fraud_status F ou R.
  fraud_report_date?: string;
}

export type AuthorizationDetailErrorCode =
  | 'authorization_selection_invalid'
  | 'invalid_key'
  | 'authorization_not_found'
  | 'authorization_unavailable'
  | 'next_authorization_unavailable'
  | 'fraud_marking_forbidden'
  | 'fraud_marking_failed'
  | 'unauthenticated'
  | 'forbidden';

// Corpo de 200, 401, 403, 404, 422 e 503: sempre a forma da tela.
export interface AuthorizationDetailScreen {
  account_id?: string;
  authorization_key?: string;
  message?: string;
  error_code?: AuthorizationDetailErrorCode;
  // Verdadeiro: a tela continua exibindo a autorização atual e só troca a mensagem.
  keep_display?: boolean;
  navigation?: DetailNavigation;
  authorization?: AuthorizationDetailView;
}

// O que o serviço devolve: o corpo recebido e o status, sem lançar erro nos status da API-1.
export interface AuthorizationDetailResult {
  data: AuthorizationDetailScreen;
  status: number;
}
