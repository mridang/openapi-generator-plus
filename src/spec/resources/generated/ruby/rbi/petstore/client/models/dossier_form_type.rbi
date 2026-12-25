# typed: true

module Petstore::Client::Models
  class DossierFormType
    DOSSIER_FORM_TYPE_UNKNOWN = T.let(T.unsafe(nil), String)
    DOSSIER_FORM_TYPE_SHORT = T.let(T.unsafe(nil), String)
    DOSSIER_FORM_TYPE_LONG = T.let(T.unsafe(nil), String)
    VALUES = T.let(T.unsafe(nil), T::Array[String])

    sig { returns(T::Array[String]) }
    def self.all_vars; end

    sig { params(arg0: T.nilable(String)).returns(T.nilable(String)) }
    def self.validate!(arg0); end
  end
end
