# typed: true

module Petstore::Client
  module Api
    class GetMemoServer
      sig { returns(String) }
      def url; end
    end

    class GetMemoServerMemos < GetMemoServer
      sig { returns(String) }
      def url; end
    end

    class StoreApi < BaseApi
      sig do
        params(
          api_client: T.nilable(::Petstore::Client::ApiClient),
          config: ::Petstore::Client::Configuration,
          authenticator: T.nilable(::Petstore::Client::Auth::Authenticator),
          scheme_authenticators: T::Hash[String, ::Petstore::Client::Auth::Authenticator]
        ).void
      end
      def initialize(api_client = T.unsafe(nil), config = T.unsafe(nil), authenticator = T.unsafe(nil), scheme_authenticators = T.unsafe(nil)); end

      AUDIT_SHELVES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::AuditShelvesOptions)).returns(Models::AuditShelvesResponse) }
      def audit_shelves(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::AuditShelvesOptions)
        ).returns(::Petstore::Client::ApiResult[Models::AuditShelvesResponse])
      end
      def audit_shelves_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::AuditShelvesOptions)).returns(::Petstore::Client::ByteStream) }
      def audit_shelves_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::AuditShelvesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def audit_shelves_as_request(options = T.unsafe(nil)); end

      AUDITR153_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::Auditr153Options)).void }
      def auditr153(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::Auditr153Options)).returns(::Petstore::Client::ApiResult[NilClass]) }
      def auditr153_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::Auditr153Options)).returns(::Petstore::Client::BuiltRequest) }
      def auditr153_as_request(options = T.unsafe(nil)); end

      COUNT_SHELVES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::CountShelvesOptions)).returns(Models::CountShelvesResponse) }
      def count_shelves(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::CountShelvesOptions)
        ).returns(::Petstore::Client::ApiResult[Models::CountShelvesResponse])
      end
      def count_shelves_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::CountShelvesOptions)).returns(::Petstore::Client::ByteStream) }
      def count_shelves_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::CountShelvesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def count_shelves_as_request(options = T.unsafe(nil)); end

      CREATE_ACCOUNT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          account: Models::Account,
          options: T.nilable(Options::CreateAccountOptions)
        ).returns(Models::Account)
      end
      def create_account(account, options = T.unsafe(nil)); end

      sig do
        params(
          account: Models::Account,
          options: T.nilable(Options::CreateAccountOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Account])
      end
      def create_account_with_http_info(account, options = T.unsafe(nil)); end

      sig do
        params(
          account: Models::Account,
          options: T.nilable(Options::CreateAccountOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def create_account_with_streaming_response(account, options = T.unsafe(nil)); end

      sig do
        params(
          account: Models::Account,
          options: T.nilable(Options::CreateAccountOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def create_account_as_request(account, options = T.unsafe(nil)); end

      DELETE_ORDER_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(order_id: Integer, options: T.nilable(Options::DeleteOrderOptions)).void }
      def delete_order(order_id, options = T.unsafe(nil)); end

      sig do
        params(
          order_id: Integer,
          options: T.nilable(Options::DeleteOrderOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def delete_order_with_http_info(order_id, options = T.unsafe(nil)); end

      sig do
        params(
          order_id: Integer,
          options: T.nilable(Options::DeleteOrderOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def delete_order_as_request(order_id, options = T.unsafe(nil)); end

      EXPORT_ORDER_LINES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::ExportOrderLinesOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::JsonLinesStream)
      end
      def export_order_lines_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ExportOrderLinesOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def export_order_lines_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      EXPORT_ORDER_PARTS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::ExportOrderPartsOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::JsonLinesStream)
      end
      def export_order_parts_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ExportOrderPartsOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def export_order_parts_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      EXPORT_ORDERS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::ExportOrdersOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::JsonLinesStream)
      end
      def export_orders_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ExportOrdersOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def export_orders_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      EXPORT_ORDERS_SEQUENCE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::ExportOrdersSequenceOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::JsonLinesStream)
      end
      def export_orders_sequence_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ExportOrdersSequenceOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def export_orders_sequence_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      EXPORT_SHELVES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ExportShelvesOptions)).returns(Models::ExportShelvesResponse) }
      def export_shelves(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ExportShelvesOptions)
        ).returns(::Petstore::Client::ApiResult[Models::ExportShelvesResponse])
      end
      def export_shelves_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ExportShelvesOptions)).returns(::Petstore::Client::ByteStream) }
      def export_shelves_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ExportShelvesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def export_shelves_as_request(options = T.unsafe(nil)); end

      FOLLOW_ORDERS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::FollowOrdersOptions)).returns(Models::Order) }
      def follow_orders(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::FollowOrdersOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Order])
      end
      def follow_orders_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::FollowOrdersOptions)).returns(::Petstore::Client::ByteStream) }
      def follow_orders_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::FollowOrdersOptions)).returns(::Petstore::Client::BuiltRequest) }
      def follow_orders_as_request(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::FollowOrdersOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::SseStream)
      end
      def follow_orders_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::FollowOrdersOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def follow_orders_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      GET_AUDIT_TRAIL_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetAuditTrailOptions)).returns(Models::ApiResponse) }
      def get_audit_trail(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetAuditTrailOptions)
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def get_audit_trail_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetAuditTrailOptions)).returns(::Petstore::Client::ByteStream) }
      def get_audit_trail_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetAuditTrailOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_audit_trail_as_request(options = T.unsafe(nil)); end

      GET_BY_SWATCH_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          path_swatch: Models::Swatch,
          options: T.nilable(Options::GetBySwatchOptions)
        ).returns(Models::Category)
      end
      def get_by_swatch(path_swatch, options = T.unsafe(nil)); end

      sig do
        params(
          path_swatch: Models::Swatch,
          options: T.nilable(Options::GetBySwatchOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Category])
      end
      def get_by_swatch_with_http_info(path_swatch, options = T.unsafe(nil)); end

      sig do
        params(
          path_swatch: Models::Swatch,
          options: T.nilable(Options::GetBySwatchOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_by_swatch_with_streaming_response(path_swatch, options = T.unsafe(nil)); end

      sig do
        params(
          path_swatch: Models::Swatch,
          options: T.nilable(Options::GetBySwatchOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_by_swatch_as_request(path_swatch, options = T.unsafe(nil)); end

      GET_DEFAULTS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetDefaultsOptions)).returns(Models::Defaults) }
      def get_defaults(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetDefaultsOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Defaults])
      end
      def get_defaults_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetDefaultsOptions)).returns(::Petstore::Client::ByteStream) }
      def get_defaults_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetDefaultsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_defaults_as_request(options = T.unsafe(nil)); end

      GET_DEPARTMENT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetDepartmentOptions)).returns(Models::Department) }
      def get_department(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetDepartmentOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Department])
      end
      def get_department_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetDepartmentOptions)).returns(::Petstore::Client::ByteStream) }
      def get_department_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetDepartmentOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_department_as_request(options = T.unsafe(nil)); end

      GET_GROUPED_CATEGORIES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::GetGroupedCategoriesOptions)
        ).returns(T::Array[T::Hash[String, Models::Category]])
      end
      def get_grouped_categories(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetGroupedCategoriesOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[T::Hash[String, Models::Category]]])
      end
      def get_grouped_categories_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetGroupedCategoriesOptions)).returns(::Petstore::Client::ByteStream) }
      def get_grouped_categories_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetGroupedCategoriesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_grouped_categories_as_request(options = T.unsafe(nil)); end

      GET_INVENTORY_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetInventoryOptions)).returns(T::Hash[String, Integer]) }
      def get_inventory(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetInventoryOptions)
        ).returns(::Petstore::Client::ApiResult[T::Hash[String, Integer]])
      end
      def get_inventory_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetInventoryOptions)).returns(::Petstore::Client::ByteStream) }
      def get_inventory_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetInventoryOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_inventory_as_request(options = T.unsafe(nil)); end

      GET_LEDGER_ENTRY_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          account_id: String,
          path_param: String,
          options: T.nilable(Options::GetLedgerEntryOptions)
        ).returns(Models::ApiResponse)
      end
      def get_ledger_entry(account_id, path_param, options = T.unsafe(nil)); end

      sig do
        params(
          account_id: String,
          path_param: String,
          options: T.nilable(Options::GetLedgerEntryOptions)
        ).returns(::Petstore::Client::ApiResult[Models::ApiResponse])
      end
      def get_ledger_entry_with_http_info(account_id, path_param, options = T.unsafe(nil)); end

      sig do
        params(
          account_id: String,
          path_param: String,
          options: T.nilable(Options::GetLedgerEntryOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_ledger_entry_with_streaming_response(account_id, path_param, options = T.unsafe(nil)); end

      sig do
        params(
          account_id: String,
          path_param: String,
          options: T.nilable(Options::GetLedgerEntryOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_ledger_entry_as_request(account_id, path_param, options = T.unsafe(nil)); end

      GET_MATRIX_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetMatrixOptions)).returns(T::Array[T::Array[Integer]]) }
      def get_matrix(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetMatrixOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[T::Array[Integer]]])
      end
      def get_matrix_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetMatrixOptions)).returns(::Petstore::Client::ByteStream) }
      def get_matrix_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetMatrixOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_matrix_as_request(options = T.unsafe(nil)); end

      GET_MEMO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::GetMemoOptions),
          server: T.nilable(GetMemoServer)
        ).returns(Models::Memo)
      end
      def get_memo(memo_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::GetMemoOptions),
          server: T.nilable(GetMemoServer)
        ).returns(::Petstore::Client::ApiResult[Models::Memo])
      end
      def get_memo_with_http_info(memo_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::GetMemoOptions),
          server: T.nilable(GetMemoServer)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_memo_with_streaming_response(memo_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::GetMemoOptions),
          server: T.nilable(GetMemoServer)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_memo_as_request(memo_id, options = T.unsafe(nil), server: T.unsafe(nil)); end

      GET_NATIVE_AMOUNT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetNativeAmountOptions)).returns(BigDecimal) }
      def get_native_amount(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetNativeAmountOptions)
        ).returns(::Petstore::Client::ApiResult[BigDecimal])
      end
      def get_native_amount_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetNativeAmountOptions)).returns(::Petstore::Client::ByteStream) }
      def get_native_amount_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetNativeAmountOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_native_amount_as_request(options = T.unsafe(nil)); end

      GET_NATIVE_VALUES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetNativeValuesOptions)).returns(Models::NativeValues) }
      def get_native_values(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetNativeValuesOptions)
        ).returns(::Petstore::Client::ApiResult[Models::NativeValues])
      end
      def get_native_values_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetNativeValuesOptions)).returns(::Petstore::Client::ByteStream) }
      def get_native_values_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetNativeValuesOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_native_values_as_request(options = T.unsafe(nil)); end

      GET_ORDER_BY_ID_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(order_id: Integer, options: T.nilable(Options::GetOrderByIdOptions)).returns(Models::Order) }
      def get_order_by_id(order_id, options = T.unsafe(nil)); end

      sig do
        params(
          order_id: Integer,
          options: T.nilable(Options::GetOrderByIdOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Order])
      end
      def get_order_by_id_with_http_info(order_id, options = T.unsafe(nil)); end

      sig do
        params(
          order_id: Integer,
          options: T.nilable(Options::GetOrderByIdOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_order_by_id_with_streaming_response(order_id, options = T.unsafe(nil)); end

      sig do
        params(
          order_id: Integer,
          options: T.nilable(Options::GetOrderByIdOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_order_by_id_as_request(order_id, options = T.unsafe(nil)); end

      GET_ORDER_BY_TRACKING_ID_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(tracking_id: String, options: Options::GetOrderByTrackingIdOptions).returns(Models::Order) }
      def get_order_by_tracking_id(tracking_id, options); end

      sig do
        params(
          tracking_id: String,
          options: Options::GetOrderByTrackingIdOptions
        ).returns(::Petstore::Client::ApiResult[Models::Order])
      end
      def get_order_by_tracking_id_with_http_info(tracking_id, options); end

      sig do
        params(
          tracking_id: String,
          options: Options::GetOrderByTrackingIdOptions
        ).returns(::Petstore::Client::ByteStream)
      end
      def get_order_by_tracking_id_with_streaming_response(tracking_id, options); end

      sig do
        params(
          tracking_id: String,
          options: Options::GetOrderByTrackingIdOptions
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def get_order_by_tracking_id_as_request(tracking_id, options); end

      GET_STOCK_ITEM_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetStockItemOptions)).returns(Models::StockItem) }
      def get_stock_item(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetStockItemOptions)
        ).returns(::Petstore::Client::ApiResult[Models::StockItem])
      end
      def get_stock_item_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetStockItemOptions)).returns(::Petstore::Client::ByteStream) }
      def get_stock_item_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetStockItemOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_stock_item_as_request(options = T.unsafe(nil)); end

      GET_SWATCH_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetSwatchOptions)).returns(Models::Swatch) }
      def get_swatch(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetSwatchOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Swatch])
      end
      def get_swatch_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetSwatchOptions)).returns(::Petstore::Client::ByteStream) }
      def get_swatch_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetSwatchOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_swatch_as_request(options = T.unsafe(nil)); end

      GET_SWATCH_GROUPS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::GetSwatchGroupsOptions)
        ).returns(T::Array[T::Hash[String, Models::Swatch]])
      end
      def get_swatch_groups(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetSwatchGroupsOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[T::Hash[String, Models::Swatch]]])
      end
      def get_swatch_groups_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetSwatchGroupsOptions)).returns(::Petstore::Client::ByteStream) }
      def get_swatch_groups_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetSwatchGroupsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_swatch_groups_as_request(options = T.unsafe(nil)); end

      GET_TIMESTAMP_GROUPS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetTimestampGroupsOptions)).returns(T::Array[T::Hash[String, Time]]) }
      def get_timestamp_groups(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetTimestampGroupsOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[T::Hash[String, Time]]])
      end
      def get_timestamp_groups_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetTimestampGroupsOptions)).returns(::Petstore::Client::ByteStream) }
      def get_timestamp_groups_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetTimestampGroupsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_timestamp_groups_as_request(options = T.unsafe(nil)); end

      GET_TREE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::GetTreeOptions)).returns(Models::TreeNode) }
      def get_tree(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::GetTreeOptions)
        ).returns(::Petstore::Client::ApiResult[Models::TreeNode])
      end
      def get_tree_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetTreeOptions)).returns(::Petstore::Client::ByteStream) }
      def get_tree_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::GetTreeOptions)).returns(::Petstore::Client::BuiltRequest) }
      def get_tree_as_request(options = T.unsafe(nil)); end

      GET_WORKSPACE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(quote: String, options: Options::GetWorkspaceOptions).returns(Models::Workspace) }
      def get_workspace(quote, options); end

      sig do
        params(
          quote: String,
          options: Options::GetWorkspaceOptions
        ).returns(::Petstore::Client::ApiResult[Models::Workspace])
      end
      def get_workspace_with_http_info(quote, options); end

      sig { params(quote: String, options: Options::GetWorkspaceOptions).returns(::Petstore::Client::ByteStream) }
      def get_workspace_with_streaming_response(quote, options); end

      sig { params(quote: String, options: Options::GetWorkspaceOptions).returns(::Petstore::Client::BuiltRequest) }
      def get_workspace_as_request(quote, options); end

      HEAD_MEMO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(memo_id: String, options: T.nilable(Options::HeadMemoOptions)).void }
      def head_memo(memo_id, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::HeadMemoOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def head_memo_with_http_info(memo_id, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::HeadMemoOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def head_memo_as_request(memo_id, options = T.unsafe(nil)); end

      LIST_NATIVE_AMOUNTS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ListNativeAmountsOptions)).returns(T::Array[BigDecimal]) }
      def list_native_amounts(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ListNativeAmountsOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[BigDecimal]])
      end
      def list_native_amounts_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListNativeAmountsOptions)).returns(::Petstore::Client::ByteStream) }
      def list_native_amounts_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ListNativeAmountsOptions)).returns(::Petstore::Client::BuiltRequest) }
      def list_native_amounts_as_request(options = T.unsafe(nil)); end

      LOOKUP_ACCOUNT_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: Options::LookupAccountOptions).returns(Models::Account) }
      def lookup_account(options); end

      sig { params(options: Options::LookupAccountOptions).returns(::Petstore::Client::ApiResult[Models::Account]) }
      def lookup_account_with_http_info(options); end

      sig { params(options: Options::LookupAccountOptions).returns(::Petstore::Client::ByteStream) }
      def lookup_account_with_streaming_response(options); end

      sig { params(options: Options::LookupAccountOptions).returns(::Petstore::Client::BuiltRequest) }
      def lookup_account_as_request(options); end

      OPTIONS_MEMO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(memo_id: String, options: T.nilable(Options::OptionsMemoOptions)).void }
      def options_memo(memo_id, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::OptionsMemoOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def options_memo_with_http_info(memo_id, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::OptionsMemoOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def options_memo_as_request(memo_id, options = T.unsafe(nil)); end

      PATCH_MEMO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          memo_id: String,
          memo: Models::Memo,
          options: T.nilable(Options::PatchMemoOptions)
        ).returns(Models::Memo)
      end
      def patch_memo(memo_id, memo, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          memo: Models::Memo,
          options: T.nilable(Options::PatchMemoOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Memo])
      end
      def patch_memo_with_http_info(memo_id, memo, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          memo: Models::Memo,
          options: T.nilable(Options::PatchMemoOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def patch_memo_with_streaming_response(memo_id, memo, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          memo: Models::Memo,
          options: T.nilable(Options::PatchMemoOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def patch_memo_as_request(memo_id, memo, options = T.unsafe(nil)); end

      PLACE_ORDER_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          order: T.nilable(Models::Order),
          options: T.nilable(Options::PlaceOrderOptions)
        ).returns(Models::Order)
      end
      def place_order(order, options = T.unsafe(nil)); end

      sig do
        params(
          order: T.nilable(Models::Order),
          options: T.nilable(Options::PlaceOrderOptions)
        ).returns(::Petstore::Client::ApiResult[Models::Order])
      end
      def place_order_with_http_info(order, options = T.unsafe(nil)); end

      sig do
        params(
          order: T.nilable(Models::Order),
          options: T.nilable(Options::PlaceOrderOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def place_order_with_streaming_response(order, options = T.unsafe(nil)); end

      sig do
        params(
          order: T.nilable(Models::Order),
          options: T.nilable(Options::PlaceOrderOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def place_order_as_request(order, options = T.unsafe(nil)); end

      PLAN_SHELVES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: Options::PlanShelvesOptions).returns(Models::File2) }
      def plan_shelves(options); end

      sig { params(options: Options::PlanShelvesOptions).returns(::Petstore::Client::ApiResult[Models::File2]) }
      def plan_shelves_with_http_info(options); end

      sig { params(options: Options::PlanShelvesOptions).returns(::Petstore::Client::ByteStream) }
      def plan_shelves_with_streaming_response(options); end

      sig { params(options: Options::PlanShelvesOptions).returns(::Petstore::Client::BuiltRequest) }
      def plan_shelves_as_request(options); end

      RESERVE_STOCK_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::ReserveStockOptions)).returns(Models::ReserveStockResponse) }
      def reserve_stock(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::ReserveStockOptions)
        ).returns(::Petstore::Client::ApiResult[Models::ReserveStockResponse])
      end
      def reserve_stock_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ReserveStockOptions)).returns(::Petstore::Client::ByteStream) }
      def reserve_stock_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::ReserveStockOptions)).returns(::Petstore::Client::BuiltRequest) }
      def reserve_stock_as_request(options = T.unsafe(nil)); end

      SEARCH_STORE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::SearchStoreOptions)).returns(T::Array[Models::Order]) }
      def search_store(options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::SearchStoreOptions)
        ).returns(::Petstore::Client::ApiResult[T::Array[Models::Order]])
      end
      def search_store_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::SearchStoreOptions)).returns(::Petstore::Client::ByteStream) }
      def search_store_with_streaming_response(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::SearchStoreOptions)).returns(::Petstore::Client::BuiltRequest) }
      def search_store_as_request(options = T.unsafe(nil)); end

      SUBMIT_ALLOWANCE_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(allowance: Models::Allowance, options: T.nilable(Options::SubmitAllowanceOptions)).void }
      def submit_allowance(allowance, options = T.unsafe(nil)); end

      sig do
        params(
          allowance: Models::Allowance,
          options: T.nilable(Options::SubmitAllowanceOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def submit_allowance_with_http_info(allowance, options = T.unsafe(nil)); end

      sig do
        params(
          allowance: Models::Allowance,
          options: T.nilable(Options::SubmitAllowanceOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def submit_allowance_as_request(allowance, options = T.unsafe(nil)); end

      SUBMIT_TICKET_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          submit_ticket: Models::SubmitTicket,
          options: T.nilable(Options::SubmitTicketOptions)
        ).returns(Models::SubmitTicket)
      end
      def submit_ticket(submit_ticket, options = T.unsafe(nil)); end

      sig do
        params(
          submit_ticket: Models::SubmitTicket,
          options: T.nilable(Options::SubmitTicketOptions)
        ).returns(::Petstore::Client::ApiResult[Models::SubmitTicket])
      end
      def submit_ticket_with_http_info(submit_ticket, options = T.unsafe(nil)); end

      sig do
        params(
          submit_ticket: Models::SubmitTicket,
          options: T.nilable(Options::SubmitTicketOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def submit_ticket_with_streaming_response(submit_ticket, options = T.unsafe(nil)); end

      sig do
        params(
          submit_ticket: Models::SubmitTicket,
          options: T.nilable(Options::SubmitTicketOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def submit_ticket_as_request(submit_ticket, options = T.unsafe(nil)); end

      SUBMIT_TICKET_0_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(options: T.nilable(Options::SubmitTicket0Options)).void }
      def submit_ticket_0(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::SubmitTicket0Options)).returns(::Petstore::Client::ApiResult[NilClass]) }
      def submit_ticket_0_with_http_info(options = T.unsafe(nil)); end

      sig { params(options: T.nilable(Options::SubmitTicket0Options)).returns(::Petstore::Client::BuiltRequest) }
      def submit_ticket_0_as_request(options = T.unsafe(nil)); end

      TICKETS_SETTINGS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          ticket_code: String,
          options: T.nilable(Options::TicketsSettingsOptions)
        ).returns(Models::TicketSettings)
      end
      def tickets_settings(ticket_code, options = T.unsafe(nil)); end

      sig do
        params(
          ticket_code: String,
          options: T.nilable(Options::TicketsSettingsOptions)
        ).returns(::Petstore::Client::ApiResult[Models::TicketSettings])
      end
      def tickets_settings_with_http_info(ticket_code, options = T.unsafe(nil)); end

      sig do
        params(
          ticket_code: String,
          options: T.nilable(Options::TicketsSettingsOptions)
        ).returns(::Petstore::Client::ByteStream)
      end
      def tickets_settings_with_streaming_response(ticket_code, options = T.unsafe(nil)); end

      sig do
        params(
          ticket_code: String,
          options: T.nilable(Options::TicketsSettingsOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def tickets_settings_as_request(ticket_code, options = T.unsafe(nil)); end

      TRACE_MEMO_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig { params(memo_id: String, options: T.nilable(Options::TraceMemoOptions)).void }
      def trace_memo(memo_id, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::TraceMemoOptions)
        ).returns(::Petstore::Client::ApiResult[NilClass])
      end
      def trace_memo_with_http_info(memo_id, options = T.unsafe(nil)); end

      sig do
        params(
          memo_id: String,
          options: T.nilable(Options::TraceMemoOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def trace_memo_as_request(memo_id, options = T.unsafe(nil)); end

      WATCH_NOTICES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::WatchNoticesOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::SseStream)
      end
      def watch_notices_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::WatchNoticesOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def watch_notices_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      WATCH_ORDER_ENVELOPES_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::WatchOrderEnvelopesOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::SseStream)
      end
      def watch_order_envelopes_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::WatchOrderEnvelopesOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def watch_order_envelopes_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      WATCH_ORDERS_METADATA = T.let(T.unsafe(nil), ::Petstore::Client::OperationMetadata)

      sig do
        params(
          options: T.nilable(Options::WatchOrdersOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::SseStream)
      end
      def watch_orders_stream(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end

      sig do
        params(
          options: T.nilable(Options::WatchOrdersOptions),
          stream_options: T.nilable(::Petstore::Client::StreamOptions)
        ).returns(::Petstore::Client::BuiltRequest)
      end
      def watch_orders_stream_as_request(options = T.unsafe(nil), stream_options = T.unsafe(nil)); end
    end
  end
end
