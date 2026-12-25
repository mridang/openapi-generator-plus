# typed: true

module Petstore::Client::Models
  class Separator
    SPACE_1 = T.let(T.unsafe(nil), String)
    VALUE_0040_0040 = T.let(T.unsafe(nil), String)
    A_B = T.let(T.unsafe(nil), String)
    A_B_2 = T.let(T.unsafe(nil), String)
    VALUES = T.let(T.unsafe(nil), T::Array[String])

    sig { returns(T::Array[String]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.validate!(arg0); end
  end
end
