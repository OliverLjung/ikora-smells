*** Test Cases ***
05_self_ref_dict
    ${x}    Evaluate    (lambda x: (x.update(self=x), x)[1])({})
    Should Be True    $x["self"] is $x
