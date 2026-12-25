# typed: true

module Petstore::Client
  module Api
    module Options
      # Required parameters have non-optional keyword arguments;
      # optional parameters default to nil.  The attr_reader types
      # are nullable only for optional parameters.  Instances are
      # frozen after construction, so only readers are exposed.
      class SetPetPreferencesOptions
        sig { returns(String) }
        attr_reader :nickname

        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :tags

        sig { returns(T.nilable(String)) }
        attr_reader :note

        sig { returns(T.nilable(Date)) }
        attr_reader :renewal_date

        sig { returns(T.nilable(Time)) }
        attr_reader :reminder

        sig { returns(T.nilable(Integer)) }
        attr_reader :interval_days

        sig { returns(T.nilable(Float)) }
        attr_reader :ratio

        sig { returns(T.nilable(T::Boolean)) }
        attr_reader :urgent

        sig { returns(T.nilable(ISO8601::Duration)) }
        attr_reader :snooze

        sig { returns(T.nilable(String)) }
        attr_reader :route

        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :aliases

        sig { returns(T.nilable(T::Hash[String, Integer])) }
        attr_reader :limits

        sig { returns(T.nilable(T::Array[String])) }
        attr_reader :labels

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
            nickname: String,
            tags: T.nilable(T::Array[String]),
            note: T.nilable(String),
            renewal_date: T.nilable(Date),
            reminder: T.nilable(Time),
            interval_days: T.nilable(Integer),
            ratio: T.nilable(Float),
            urgent: T.nilable(T::Boolean),
            snooze: T.nilable(ISO8601::Duration),
            route: T.nilable(String),
            aliases: T.nilable(T::Array[String]),
            limits: T.nilable(T::Hash[String, Integer]),
            labels: T.nilable(T::Array[String]),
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
        def initialize(nickname:, tags: T.unsafe(nil), note: T.unsafe(nil), renewal_date: T.unsafe(nil), reminder: T.unsafe(nil), interval_days: T.unsafe(nil), ratio: T.unsafe(nil), urgent: T.unsafe(nil), snooze: T.unsafe(nil), route: T.unsafe(nil), aliases: T.unsafe(nil), limits: T.unsafe(nil), labels: T.unsafe(nil), timeout: T.unsafe(nil), headers: T.unsafe(nil), max_retries: T.unsafe(nil), raw_query: T.unsafe(nil), raw_body: T.unsafe(nil), omit_headers: T.unsafe(nil), request_url: T.unsafe(nil), should_retry: T.unsafe(nil)); end
      end
    end
  end
end
