# typed: true

module Petstore::Client
  module Api
    module Options
      # Required parameters have non-optional keyword arguments;
      # optional parameters default to nil.  The attr_reader types
      # are nullable only for optional parameters.  Instances are
      # frozen after construction, so only readers are exposed.
      class FindPetsByStatusOptions
        sig { returns(T.nilable(String)) }
        attr_reader :status

        sig { returns(T.nilable(T::Hash[String, String])) }
        attr_reader :filter

        sig { returns(T.nilable(Date)) }
        attr_reader :born_after

        sig { returns(T.nilable(Integer)) }
        attr_reader :n2nd_page

        sig { returns(T.nilable(Date)) }
        attr_reader :report_date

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
            status: T.nilable(String),
            filter: T.nilable(T::Hash[String, String]),
            born_after: T.nilable(Date),
            n2nd_page: T.nilable(Integer),
            report_date: T.nilable(Date),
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
        def initialize(status: T.unsafe(nil), filter: T.unsafe(nil), born_after: T.unsafe(nil), n2nd_page: T.unsafe(nil), report_date: T.unsafe(nil), timeout: T.unsafe(nil), headers: T.unsafe(nil), max_retries: T.unsafe(nil), raw_query: T.unsafe(nil), raw_body: T.unsafe(nil), omit_headers: T.unsafe(nil), request_url: T.unsafe(nil), should_retry: T.unsafe(nil)); end
      end
    end
  end
end
