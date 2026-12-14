*** Test Cases ***
04_self_ref_list
    ${x}    Evaluate    (lambda x: (x.append(x), x)[1])([])
    Should Be Equal As Integers    ${{len($x)}}    1
