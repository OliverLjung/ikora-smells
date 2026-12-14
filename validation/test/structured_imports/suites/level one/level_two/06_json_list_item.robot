*** Settings ***
Variables    ../../../data files/nested.json
Resource    ../${FILES}[0]
*** Test Cases ***
06_json_list_item
    Shared Action
