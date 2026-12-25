# typed: true

module Petstore::Client::Models
  class Stage
    ON_HOLD = T.let(T.unsafe(nil), String)
    ACTIVE = T.let(T.unsafe(nil), String)
    ACTIVE2 = T.let(T.unsafe(nil), String)
    VALUES = T.let(T.unsafe(nil), T::Array[String])

    sig { returns(T::Array[String]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.validate!(arg0); end
  end
end
