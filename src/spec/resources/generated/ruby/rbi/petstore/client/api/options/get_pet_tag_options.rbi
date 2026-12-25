# typed: true

module Petstore::Client
  module Api
    module Options
      # Required parameters have non-optional keyword arguments;
      # optional parameters default to nil.  The attr_reader types
      # are nullable only for optional parameters.  Instances are
      # frozen after construction, so only readers are exposed.
      class GetPetTagOptions
        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :colors

        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :sizes

        sig { returns(T.nilable(String)) }
        attr_reader :filter

        sig { returns(T.nilable(String)) }
        attr_reader :revision

        sig { returns(T.nilable(Models::PetCriteria)) }
        attr_reader :criteria

        sig { returns(T.nilable(Models::PetCriteria)) }
        attr_reader :criteria_csv

        sig { returns(T.nilable(Models::PetCriteria)) }
        attr_reader :criteria_deep

        sig { returns(T.nilable(String)) }
        attr_reader :fingerprint

        sig { returns(T.nilable(Models::PetCriteria)) }
        attr_reader :x_criteria

        sig { returns(T.nilable(String)) }
        attr_reader :x_fingerprint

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
            colors: T.nilable(T::Array[String]),
            sizes: T.nilable(T::Array[String]),
            filter: T.nilable(String),
            revision: T.nilable(String),
            criteria: T.nilable(Models::PetCriteria),
            criteria_csv: T.nilable(Models::PetCriteria),
            criteria_deep: T.nilable(Models::PetCriteria),
            fingerprint: T.nilable(String),
            x_criteria: T.nilable(Models::PetCriteria),
            x_fingerprint: T.nilable(String),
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
        def initialize(colors: T.unsafe(nil), sizes: T.unsafe(nil), filter: T.unsafe(nil), revision: T.unsafe(nil), criteria: T.unsafe(nil), criteria_csv: T.unsafe(nil), criteria_deep: T.unsafe(nil), fingerprint: T.unsafe(nil), x_criteria: T.unsafe(nil), x_fingerprint: T.unsafe(nil), timeout: T.unsafe(nil), headers: T.unsafe(nil), max_retries: T.unsafe(nil), raw_query: T.unsafe(nil), raw_body: T.unsafe(nil), omit_headers: T.unsafe(nil), request_url: T.unsafe(nil), should_retry: T.unsafe(nil)); end
      end
    end
  end
end
