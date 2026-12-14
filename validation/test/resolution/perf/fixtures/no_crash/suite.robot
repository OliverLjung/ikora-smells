*** Settings ***

*** Variables ***
@{ITEMS}    h1    h2    h3    h4    h5    h6
@{ONE}      h1

*** Test Cases ***
N1 Exhausting Loop With Unsupported Expression
    Churn    ${ITEMS}

N2 Twin Exhausting Loop With Unsupported Expression
    Churn    ${ITEMS}

N3 Control Single Item With Unsupported Expression
    Churn    ${ONE}

*** Keywords ***
Churn
    [Arguments]    ${items}
    FOR    ${a}    IN    @{items}
        FOR    ${b}    IN    @{items}
            FOR    ${c}    IN    @{items}
                ${v}    Evaluate    __import__('os').getpid() + len('${a}${b}${c}')
                Run Keyword    Log    ${v}
            END
        END
    END
