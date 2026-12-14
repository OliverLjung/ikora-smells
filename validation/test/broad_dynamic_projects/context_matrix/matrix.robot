*** Settings ***
Library    Collections
Library    String
Variables    data.yaml
Variables    data.json
*** Test Cases ***
eval_dict_pop / direct
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    Run Keyword    ${target}

eval_dict_pop / forward
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    Forward Target    ${target}

eval_dict_pop / wrapper
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    Run Keyword And Return Status    ${target}

eval_dict_pop / if
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    IF    True
        Run Keyword    ${target}
    END

eval_dict_pop / for
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    FOR    ${probe}    IN    one
        Run Keyword    ${target}
    END

eval_dict_pop / group
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    GROUP    dispatch
        Run Keyword    ${target}
    END

eval_dict_pop / expect
    ${target}    Evaluate    {"name": "Target Action"}.pop("name")
    Run Keyword And Expect Error    *unlikely*    Fail    unlikely
    Run Keyword    ${target}

eval_title / direct
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    Run Keyword    ${target}

eval_title / forward
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    Forward Target    ${target}

eval_title / wrapper
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    Run Keyword And Return Status    ${target}

eval_title / if
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    IF    True
        Run Keyword    ${target}
    END

eval_title / for
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    FOR    ${probe}    IN    one
        Run Keyword    ${target}
    END

eval_title / group
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    GROUP    dispatch
        Run Keyword    ${target}
    END

eval_title / expect
    ${target}    Evaluate    "target action".capitalize().replace("action", "Action")
    Run Keyword And Expect Error    *unlikely*    Fail    unlikely
    Run Keyword    ${target}

eval_json_roundtrip / direct
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    Run Keyword    ${target}

eval_json_roundtrip / forward
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    Forward Target    ${target}

eval_json_roundtrip / wrapper
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    Run Keyword And Return Status    ${target}

eval_json_roundtrip / if
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    IF    True
        Run Keyword    ${target}
    END

eval_json_roundtrip / for
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    FOR    ${probe}    IN    one
        Run Keyword    ${target}
    END

eval_json_roundtrip / group
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    GROUP    dispatch
        Run Keyword    ${target}
    END

eval_json_roundtrip / expect
    ${target}    Evaluate    json.loads(json.dumps("Target Action"))    modules=json
    Run Keyword And Expect Error    *unlikely*    Fail    unlikely
    Run Keyword    ${target}

*** Keywords ***
Target Action
    No Operation
Forward Target
    [Arguments]    ${target}
    Run Keyword    ${target}
