# typed: true

module Petstore::Client
  module Api
    module Options
      # Required parameters have non-optional keyword arguments;
      # optional parameters default to nil.  The attr_reader types
      # are nullable only for optional parameters.  Instances are
      # frozen after construction, so only readers are exposed.
      class GetNativeValuesOptions
        sig { returns(T.nilable(IPAddr)) }
        attr_reader :address4

        sig { returns(T.nilable(ISO8601::Duration)) }
        attr_reader :delay

        sig { returns(T.nilable(BigDecimal)) }
        attr_reader :amount

        sig { returns(T.nilable(T::Boolean)) }
        attr_reader :wait

        sig { returns(T.nilable(T::Boolean)) }
        attr_reader :to_string

        sig { returns(T.nilable(IPAddr)) }
        attr_reader :x_address6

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
            address4: T.nilable(IPAddr),
            delay: T.nilable(ISO8601::Duration),
            amount: T.nilable(BigDecimal),
            wait: T.nilable(T::Boolean),
            to_string: T.nilable(T::Boolean),
            x_address6: T.nilable(IPAddr),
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
        def initialize(address4: T.unsafe(nil), delay: T.unsafe(nil), amount: T.unsafe(nil), wait: T.unsafe(nil), to_string: T.unsafe(nil), x_address6: T.unsafe(nil), timeout: T.unsafe(nil), headers: T.unsafe(nil), max_retries: T.unsafe(nil), raw_query: T.unsafe(nil), raw_body: T.unsafe(nil), omit_headers: T.unsafe(nil), request_url: T.unsafe(nil), should_retry: T.unsafe(nil)); end
      end
    end
  end
end
