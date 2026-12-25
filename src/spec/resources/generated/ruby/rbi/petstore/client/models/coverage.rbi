# typed: true

module Petstore::Client::Models
  class Coverage
    BASIC = T.let(T.unsafe(nil), String)
    TRY = T.let(T.unsafe(nil), String)
    CLASS = T.let(T.unsafe(nil), String)
    GOLD = T.let(T.unsafe(nil), String)
    VALUES = T.let(T.unsafe(nil), T::Array[String])

    sig { returns(T::Array[String]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.validate!(arg0); end
  end
end
