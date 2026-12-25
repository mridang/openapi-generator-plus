# typed: true

module Petstore::Client
  module Api
    module Options
      # Required parameters have non-optional keyword arguments;
      # optional parameters default to nil.  The attr_reader types
      # are nullable only for optional parameters.  Instances are
      # frozen after construction, so only readers are exposed.
      class UploadPetDocumentOptions
        sig { returns(::Petstore::Client::BodySource) }
        attr_reader :file

        sig { returns(T.nilable(String)) }
        attr_reader :document_type

        sig { returns(T.nilable(String)) }
        attr_reader :notes

        sig { returns(T.nilable(T::Boolean)) }
        attr_reader :is_primary

        sig { returns(T.nilable(Integer)) }
        attr_reader :page_count

        sig { returns(T.nilable(Time)) }
        attr_reader :taken_at

        sig { returns(T.nilable(Models::Swatch)) }
        attr_reader :swatch

        sig { returns(T.nilable(Numeric)) }
        attr_reader :timeout

        sig { returns(T.nilable(T::Hash[String, String])) }
        attr_reader :headers

        sig { returns(T.nilable(Integer)) }
        attr_reader :max_retries

        sig { returns(T.nilable(String)) }
        attr_reader :raw_query

        sig { returns(T.nilable(T::Hash[String, T.untyped])) }
        attr_reader :raw_body

        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :omit_headers

        sig { returns(T.nilable(String)) }
        attr_reader :request_url

        sig { returns(T.nilable(T.proc.params(arg0: ::Petstore::Client::RetryInfo, arg1: T::Boolean).returns(T::Boolean))) }
        attr_reader :should_retry

        sig do
          params(
            file: ::Petstore::Client::BodySource,
            document_type: T.nilable(String),
            notes: T.nilable(String),
            is_primary: T.nilable(T::Boolean),
            page_count: T.nilable(Integer),
            taken_at: T.nilable(Time),
            swatch: T.nilable(Models::Swatch),
            timeout: T.nilable(Numeric),
            headers: T.nilable(T::Hash[String, String]),
            max_retries: T.nilable(Integer),
            raw_query: T.nilable(String),
            raw_body: T.nilable(T::Hash[String, T.untyped]),
            omit_headers: T.nilable(T::Array[String]),
            request_url: T.nilable(String),
            should_retry: T.nilable(T.proc.params(arg0: ::Petstore::Client::RetryInfo, arg1: T::Boolean).returns(T::Boolean))
          ).void
        end
        def initialize(file:, document_type: T.unsafe(nil), notes: T.unsafe(nil), is_primary: T.unsafe(nil), page_count: T.unsafe(nil), taken_at: T.unsafe(nil), swatch: T.unsafe(nil), timeout: T.unsafe(nil), headers: T.unsafe(nil), max_retries: T.unsafe(nil), raw_query: T.unsafe(nil), raw_body: T.unsafe(nil), omit_headers: T.unsafe(nil), request_url: T.unsafe(nil), should_retry: T.unsafe(nil)); end
      end
    end
  end
end
