// Tipos da operação interact-account-authorization-summary (API-1 da 007, estendida pela 008).
// Espelham os DTOs do api: nomes em snake_case e campo sem valor omitido (opcional).

export type AuthorizationSummaryAction =
  | 'ENTER'
  | 'PF3'
  | 'BACK_TO_MENU'
  | 'PF1'
  | 'PF2'
  | 'PF4'
  | 'PF5'
  | 'PF6'
  | 'PF7'
  | 'PF8'
  | 'PF9'
  | 'PF10'
  | 'PF11'
  | 'PF12'
  | 'OPEN_SCREEN'
  | 'RETURN_FROM_DETAIL';

// Uma linha da lista marcada pelo usuário (só em ENTER; marca em branco não conta).
export interface AuthorizationRowSelection {
  // Número da linha como texto (1 a 5); fora disso, ou linha sem autorização, o api recusa com invalid_selection.
  row: string;
  // Só S ou s seleciona.
  value: string;
  // Chave da linha como recebida em AuthorizationListRow.
  authorization_key?: string;
}

export interface AuthorizationSummaryInteraction {
  action: AuthorizationSummaryAction;
  // Texto como digitado, sem tratamento. Só é lido em ENTER sem linha marcada.
  account_id?: string;
  selections?: AuthorizationRowSelection[];
}

export interface AuthorizationSummaryNavigation {
  target: 'main_menu' | 'authorization_detail';
  url: string;
}

export interface AuthorizationSummaryCustomer {
  customer_id?: number;
  name?: string;
  address_line_1?: string;
  address_line_2?: string;
  phone?: string;
}

export interface AuthorizationSummaryAccount {
  account_id?: number;
  credit_limit?: number;
  cash_credit_limit?: number;
}

export interface AuthorizationSummaryTotals {
  approved_auth_count?: number;
  approved_auth_amount?: number;
  declined_auth_count?: number;
  declined_auth_amount?: number;
  credit_balance?: number;
  cash_balance?: number;
}

export type AuthorizationSummaryErrorCode =
  | 'account_id_required'
  | 'account_id_not_numeric'
  | 'account_id_invalid_length'
  | 'invalid_key'
  | 'account_not_found_in_xref'
  | 'account_not_found'
  | 'customer_not_found'
  | 'xref_unavailable'
  | 'account_unavailable'
  | 'customer_unavailable'
  | 'summary_unavailable'
  | 'authorization_list_unavailable'
  | 'end_of_list'
  | 'start_of_list'
  | 'no_list_displayed'
  | 'invalid_selection'
  | 'multiple_selection';

export interface AuthorizationListRow {
  row_number: number;
  // Data e hora da autorização (17 dígitos); usada só para a seleção, não exibida.
  authorization_key: string;
  transaction_id: string;
  // AAMMDD como guardada; a tela exibe MM/DD/AA.
  original_date: string;
  original_time: string;
  auth_type?: string;
  // A quando o código de resposta é 00; D com qualquer outro.
  approval_status: 'A' | 'D';
  match_status: 'P' | 'D' | 'E' | 'M';
  // Formato brasileiro, por exemplo 1.250,00.
  approved_amount: string;
}

export interface AuthorizationList {
  page_number: number;
  has_next_page: boolean;
  // De zero a cinco linhas, só as que têm autorização.
  rows: AuthorizationListRow[];
}

export interface SelectedAuthorization {
  account_id: number;
  authorization_key: string;
  transaction_id: string;
}

// Corpo de 200, 404, 409, 422 e 503.
export interface AuthorizationSummaryScreen {
  account_id?: string;
  message?: string;
  error_code?: AuthorizationSummaryErrorCode;
  focus_field?: 'account_id';
  navigation?: AuthorizationSummaryNavigation;
  customer?: AuthorizationSummaryCustomer;
  account?: AuthorizationSummaryAccount;
  summary?: AuthorizationSummaryTotals;
  authorization_list?: AuthorizationList;
  selected_authorization?: SelectedAuthorization;
}

// Corpo de 401 e 403.
export interface AuthorizationSummaryAccessError {
  status: 'F';
  code: 'unauthenticated' | 'forbidden';
  message?: string;
}

export type AuthorizationSummaryResponseBody =
  | AuthorizationSummaryScreen
  | AuthorizationSummaryAccessError;

// O que o serviço devolve: o corpo recebido e o status, sem lançar erro nos status da API-1.
export interface AuthorizationSummaryResult {
  data: AuthorizationSummaryResponseBody;
  status: number;
}
