# typed: true

module Petstore::Client::Models
  class Bucket
    NUMBER_0 = T.let(T.unsafe(nil), Integer)
    NUMBER_1 = T.let(T.unsafe(nil), Integer)
    NUMBER_2 = T.let(T.unsafe(nil), Integer)
    NUMBER_4 = T.let(T.unsafe(nil), Integer)
    NUMBER_8 = T.let(T.unsafe(nil), Integer)
    NUMBER_12 = T.let(T.unsafe(nil), Integer)
    VALUES = T.let(T.unsafe(nil), T::Array[Integer])

    sig { returns(T::Array[Integer]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(Integer)).returns(T.nilable(Integer)) }
    def self.validate!(arg0); end
  end
end
