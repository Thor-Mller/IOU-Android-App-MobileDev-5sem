import {setGlobalOptions} from "firebase-functions";
import {initializeApp} from "firebase-admin/app";
import {getDataConnect} from "firebase-admin/data-connect";
import {getMessaging} from "firebase-admin/messaging";
import {onMutationExecuted} from "firebase-functions/dataconnect";

setGlobalOptions({maxInstances: 10});

initializeApp();

// Must match serviceId and location in dataconnect/dataconnect.yaml
const SERVICE_ID = "iou-android-app-mobiledev-5sem";
const LOCATION = "europe-west4";

const dataConnect = getDataConnect({
  serviceId: SERVICE_ID,
  location: LOCATION,
});

interface CreateExpenseVariables {
  name: string;
  amount: number; // in øre (cents)
  groupId: string;
}

interface GroupMembersResponse {
  group: {
    name: string;
  } | null;
  groupUsers: Array<{
    user: {
      id: string;
      username: string;
      fcmToken: string | null;
    };
  }>;
}

// Runs with admin privileges, so it bypasses @auth and can read fcmTokens
const GROUP_MEMBERS_QUERY = `
  query GroupMembersForNotification($groupId: UUID!) {
    group(key: { id: $groupId }) {
      name
    }
    groupUsers(where: { groupId: { eq: $groupId } }) {
      user {
        id
        username
        fcmToken
      }
    }
  }
`;

/**
 * Formats an amount in øre the same way the app does (e.g. 12550 -> "125.50").
 * @param {number} cents Amount in øre.
 * @return {string} Formatted amount in kr.
 */
function formatKr(cents: number): string {
  const whole = Math.trunc(cents / 100);
  const rem = Math.abs(cents % 100);
  return rem === 0 ?
    `${whole} kr.` :
    `${whole}.${rem.toString().padStart(2, "0")} kr.`;
}

export const notifyGroupOnExpense = onMutationExecuted(
  {
    region: LOCATION,
    service: SERVICE_ID,
    connector: "example", // connectorId in dataconnect/example/connector.yaml
    operation: "CreateExpense",
  },
  async (event) => {
    const payload = event.data.payload;

    // Skip if the mutation failed or a @check rejected it
    if (payload.errors && payload.errors.length > 0) {
      return;
    }

    const {name, amount, groupId} =
      payload.variables as CreateExpenseVariables;
    const creatorUid = event.authId;

    const {data} = await dataConnect.executeGraphqlRead<
      GroupMembersResponse,
      {groupId: string}
    >(GROUP_MEMBERS_QUERY, {variables: {groupId}});

    const members = data.groupUsers.map((member) => member.user);
    const creatorName =
      members.find((user) => user.id === creatorUid)?.username ?? "Someone";
    const groupName = data.group?.name ?? "your group";

    // Everyone except the creator who has a saved token
    const recipientTokens = members
      .filter((user) => user.id !== creatorUid && user.fcmToken)
      .map((user) => user.fcmToken as string);

    if (recipientTokens.length === 0) {
      return;
    }

    const response = await getMessaging().sendEachForMulticast({
      tokens: recipientTokens,
      notification: {
        title: `New expense in ${groupName}`,
        body: `${creatorName} added "${name}" (${formatKr(amount)})`,
      },
      data: {
        type: "NEW_EXPENSE",
        groupId: groupId,
      },
    });

    console.log(
      `New expense notifications: ${response.successCount} sent, ` +
      `${response.failureCount} failed.`
    );
  }
);
